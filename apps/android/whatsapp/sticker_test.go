package main

import (
	"bytes"
	"crypto/sha256"
	"encoding/base64"
	"encoding/binary"
	"testing"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
)

func TestAnimatedStickerBindsAudioAndDuration(t *testing.T) {
	source := appendChunk([]byte("RIFF\x00\x00\x00\x00WEBP"), "VP8 ", []byte{1, 2, 3})
	audio := []byte("sample audio")
	got, err := animatedSticker(source, audio, 3700)
	if err != nil {
		t.Fatal(err)
	}
	if size := binary.LittleEndian.Uint32(got[4:8]); int(size) != len(got)-8 {
		t.Fatalf("incorrect RIFF size: %d", size)
	}
	frame := bytes.Index(got, []byte("ANMF")) + 8
	duration := got[frame+12 : frame+15]
	if ms := int(duration[0]) | int(duration[1])<<8 | int(duration[2])<<16; ms != 3700 {
		t.Fatalf("incorrect frame duration: %d", ms)
	}
	hash := sha256.Sum256(audio)
	if !bytes.Contains(got, []byte(base64.StdEncoding.EncodeToString(hash[:]))) {
		t.Fatal("audio hash missing from sticker")
	}
	if _, err := animatedSticker(source, audio, 10_001); err == nil {
		t.Fatal("duration limit not enforced")
	}
}

func TestStickerMessageKeepsBothAttachmentsAfterSerialization(t *testing.T) {
	image := whatsmeow.UploadResponse{URL: "https://example.test/image", FileLength: 400}
	audio := whatsmeow.UploadResponse{URL: "https://example.test/audio", FileLength: 800}
	encoded, err := proto.Marshal(buildMessage(image, audio, 3700))
	if err != nil {
		t.Fatal(err)
	}
	var decoded waE2E.Message
	if err := proto.Unmarshal(encoded, &decoded); err != nil {
		t.Fatal(err)
	}
	sticker := decoded.GetAudioStickerMessage().GetMessage().GetStickerMessage()
	clip := sticker.GetAudioMessage()
	if len(decoded.GetMessageContextInfo().GetMessageSecret()) != 32 ||
		sticker.GetURL() != image.URL || !sticker.GetIsAnimated() || sticker.GetWidth() != 512 ||
		clip.GetURL() != audio.URL || clip.GetMimetype() != "audio/ogg; codecs=opus" || clip.GetSeconds() != 4 {
		t.Fatal("sticker message lost image or audio metadata")
	}
}

func TestOnlyAMatchingPrimaryDeviceDeliveryCanFinishTheSend(t *testing.T) {
	receipt := &events.Receipt{
		MessageSource: types.MessageSource{Sender: types.NewJID("100", types.HiddenUserServer)},
		MessageIDs:    []types.MessageID{"sticker-id"},
		Type:          types.ReceiptTypeSender,
	}
	if !isPrimaryDelivery(receipt, "sticker-id") || isPrimaryDelivery(receipt, "another-message") {
		t.Fatal("delivery must match this sticker's ID")
	}
	receipt.Sender.Device = 1
	if isPrimaryDelivery(receipt, "sticker-id") {
		t.Fatal("a companion device should not finish the send")
	}
	receipt.Sender.Device = 0
	receipt.Type = types.ReceiptTypeRetry
	if isPrimaryDelivery(receipt, "sticker-id") {
		t.Fatal("a decryption retry is not a delivery receipt")
	}
}
