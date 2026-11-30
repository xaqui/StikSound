package main

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"errors"
	"io"
	"os"
	"slices"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
)

const maxMediaBytes = 950_000

func readMedia(path string) ([]byte, error) {
	file, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer file.Close()
	data, err := io.ReadAll(io.LimitReader(file, maxMediaBytes+1))
	if err != nil {
		return nil, err
	}
	if len(data) == 0 || len(data) > maxMediaBytes {
		return nil, errors.New("invalid media size")
	}
	return data, nil
}

func prepare(req request) ([]byte, []byte, error) {
	image, err := readMedia(req.Image)
	if err != nil {
		return nil, nil, errors.New("encode-frame")
	}
	audio, err := readMedia(req.Audio)
	if err != nil {
		return nil, nil, errors.New("encode-audio")
	}
	if !validOpusHeader(audio) {
		return nil, nil, errors.New("encode-audio")
	}
	sticker, err := animatedSticker(image, audio, req.DurationMs)
	if err != nil { return nil, nil, errors.New("encode-frame") }
	return sticker, audio, nil
}

// Ogg page headers have a variable-length segment table.
func validOpusHeader(audio []byte) bool {
	if len(audio) < 28 || !bytes.HasPrefix(audio, []byte("OggS")) || audio[4] != 0 || audio[5]&2 == 0 {
		return false
	}
	segments := int(audio[26])
	offset := 27 + segments
	if segments == 0 || offset > len(audio) { return false }
	packetSize := 0
	for _, size := range audio[27:offset] {
		packetSize += int(size)
		if size < 255 {
			return packetSize >= 19 && offset+packetSize <= len(audio) &&
				string(audio[offset:offset+8]) == "OpusHead" && audio[offset+9] == 1
		}
	}
	return false
}

func animatedSticker(image, audio []byte, durationMs int) ([]byte, error) {
	if len(image) < 20 || string(image[:4]) != "RIFF" || string(image[8:12]) != "WEBP" ||
		durationMs < 100 || durationMs > 10_000 {
		return nil, errors.New("invalid source frame or duration")
	}
	frame := make([]byte, 16)
	// x and y remain at zero. The width and height are stored minus one.
	put24(frame[6:], 511)
	put24(frame[9:], 511)
	put24(frame[12:], durationMs)
	frame[15] = 2       // Do not blend with a previous frame.
	flags := byte(0x0a) // Animation and EXIF.
	foundImage := false
	for offset := 12; offset+8 <= len(image); {
		size := int(binary.LittleEndian.Uint32(image[offset+4:]))
		end := offset + 8 + size + size%2
		if size < 0 || end < offset || end > len(image) {
			return nil, errors.New("invalid WebP chunk")
		}
		switch string(image[offset : offset+4]) {
		case "ALPH":
			flags |= 0x10
			frame = append(frame, image[offset:end]...)
		case "VP8 ", "VP8L":
			foundImage = true
			frame = append(frame, image[offset:end]...)
		}
		offset = end
	}
	if !foundImage {
		return nil, errors.New("missing WebP image data")
	}

	hash := sha256.Sum256(audio)
	meta, err := json.Marshal(map[string]any{
		"sticker-pack-id":        "app.stiksound.android",
		"sticker-pack-name":      "StikSound",
		"sticker-pack-publisher": "StikSound",
		"emojis":                 []string{"🔊"},
		"sound-sha256":           base64.StdEncoding.EncodeToString(hash[:]),
	})
	if err != nil {
		return nil, err
	}
	// Big-endian TIFF with a single undefined tag (0x5741) and no next IFD.
	exif := []byte{'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x57, 0x41, 0, 7,
		0, 0, 0, 0, 0, 0, 0, 26, 0, 0, 0, 0}
	binary.BigEndian.PutUint32(exif[14:], uint32(len(meta)))
	exif = append(exif, meta...)

	canvas := make([]byte, 10)
	canvas[0] = flags
	put24(canvas[4:], 511)
	put24(canvas[7:], 511)
	webp := []byte("RIFF\x00\x00\x00\x00WEBP")
	webp = appendChunk(webp, "VP8X", canvas)
	webp = appendChunk(webp, "ANIM", []byte{0, 0, 0, 0, 1, 0})
	webp = appendChunk(webp, "ANMF", frame)
	webp = appendChunk(webp, "EXIF", exif)
	if len(webp) > maxMediaBytes {
		return nil, errors.New("sticker exceeds media limit")
	}
	binary.LittleEndian.PutUint32(webp[4:], uint32(len(webp)-8))
	return webp, nil
}

func put24(dst []byte, value int) {
	dst[0] = byte(value)
	dst[1] = byte(value >> 8)
	dst[2] = byte(value >> 16)
}

func appendChunk(dst []byte, name string, data []byte) []byte {
	dst = append(dst, name...)
	dst = binary.LittleEndian.AppendUint32(dst, uint32(len(data)))
	dst = append(dst, data...)
	if len(data)%2 != 0 {
		dst = append(dst, 0)
	}
	return dst
}

func sendToSelf(ctx context.Context, client *whatsmeow.Client, sticker, audio []byte, durationMs int) reply {
	if client.Store.ID == nil {
		return reply{Error: "not-linked"}
	}
	self := client.Store.ID.ToNonAD()
	uploadedAudio, err := client.Upload(ctx, audio, whatsmeow.MediaAudio)
	if err != nil {
		return reply{Error: "upload-failed"}
	}
	uploadedImage, err := client.Upload(ctx, sticker, whatsmeow.MediaImage)
	if err != nil {
		return reply{Error: "upload-failed"}
	}
	id := client.GenerateMessageID()
	delivered := make(chan struct{}, 1)
	handler := client.AddEventHandler(func(event any) {
		receipt, ok := event.(*events.Receipt)
		if !ok || !isPrimaryDelivery(receipt, id) {
			return
		}
		select {
		case delivered <- struct{}{}:
		default:
		}
	})
	defer client.RemoveEventHandler(handler)
	_, err = client.SendMessage(ctx, self, buildMessage(uploadedImage, uploadedAudio, durationMs),
		whatsmeow.SendRequestExtra{ID: id, Timeout: 20 * time.Second})
	if err != nil {
		return reply{Error: "send-failed"}
	}
	// A server acknowledgement precedes delivery. Keep the linked device available
	// for the phone's Signal retry receipts before closing this connection.
	window := time.NewTimer(30 * time.Second)
	defer window.Stop()
	select {
	case <-delivered:
		return reply{State: "delivered"}
	case <-window.C:
		return reply{State: "accepted"}
	case <-ctx.Done():
		return reply{State: "accepted"}
	}
}

func isPrimaryDelivery(receipt *events.Receipt, id types.MessageID) bool {
	if receipt.Sender.IsEmpty() || receipt.Sender.Device != 0 || !slices.Contains(receipt.MessageIDs, id) {
		return false
	}
	switch receipt.Type {
	case types.ReceiptTypeDelivered, types.ReceiptTypeSender, types.ReceiptTypeRead, types.ReceiptTypeReadSelf:
		return true
	default:
		return false
	}
}

func buildMessage(image, audio whatsmeow.UploadResponse, durationMs int) *waE2E.Message {
	timestamp := proto.Int64(time.Now().Unix())
	secret := make([]byte, 32)
	rand.Read(secret)
	clip := &waE2E.AudioMessage{
		URL:               proto.String(audio.URL),
		DirectPath:        proto.String(audio.DirectPath),
		Mimetype:          proto.String("audio/ogg; codecs=opus"),
		MediaKey:          audio.MediaKey,
		FileSHA256:        audio.FileSHA256,
		FileEncSHA256:     audio.FileEncSHA256,
		FileLength:        proto.Uint64(audio.FileLength),
		MediaKeyTimestamp: timestamp,
		Seconds:           proto.Uint32(uint32((durationMs + 999) / 1000)),
	}
	sticker := &waE2E.StickerMessage{
		URL:               proto.String(image.URL),
		DirectPath:        proto.String(image.DirectPath),
		Mimetype:          proto.String("image/webp"),
		MediaKey:          image.MediaKey,
		FileSHA256:        image.FileSHA256,
		FileEncSHA256:     image.FileEncSHA256,
		FileLength:        proto.Uint64(image.FileLength),
		MediaKeyTimestamp: timestamp,
		Width:             proto.Uint32(512),
		Height:            proto.Uint32(512),
		IsAnimated:        proto.Bool(true),
		Premium:           proto.Int32(0),
		Audio:             &waE2E.StickerMessage_AudioMessage{AudioMessage: clip},
	}
	return &waE2E.Message{
		MessageContextInfo: &waE2E.MessageContextInfo{MessageSecret: secret},
		AudioStickerMessage: &waE2E.FutureProofMessage{
			Message: &waE2E.Message{StickerMessage: sticker},
		},
	}
}
