package main

import (
	"context"
	"encoding/json"
	"io"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"time"

	_ "github.com/mattn/go-sqlite3"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/store/sqlstore"
)

type request struct {
	Operation  string
	Directory  string
	Phone      string
	Image      string
	Audio      string
	DurationMs int
}

type reply struct {
	State string `json:"state,omitempty"`
	Code  string `json:"code,omitempty"`
	Error string `json:"error,omitempty"`
}

var phonePattern = regexp.MustCompile(`^[1-9][0-9]{6,14}$`)

func main() {
	encoder := json.NewEncoder(os.Stdout)
	var req request
	if err := json.NewDecoder(io.LimitReader(os.Stdin, 8192)).Decode(&req); err != nil {
		_ = encoder.Encode(reply{Error: "internal"})
		return
	}
	result := run(req, encoder)
	_ = encoder.Encode(result)
}

func run(req request, encoder *json.Encoder) reply {
	if !filepath.IsAbs(req.Directory) {
		return reply{Error: "internal"}
	}
	timeout := 55 * time.Second
	if req.Operation == "pair" {
		timeout = 155 * time.Second
	} else if req.Operation == "send" {
		timeout = 95 * time.Second
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()

	if err := os.MkdirAll(req.Directory, 0700); err != nil {
		return reply{Error: "internal"}
	}
	dsn := url.URL{Scheme: "file", Path: filepath.Join(req.Directory, "device.db"),
		RawQuery: "_foreign_keys=on&_busy_timeout=5000&_journal_mode=WAL"}
	container, err := sqlstore.New(ctx, "sqlite3", dsn.String(), nil)
	if err != nil {
		return reply{Error: "internal"}
	}
	defer container.Close()
	device, err := container.GetFirstDevice(ctx)
	if err != nil {
		return reply{Error: "internal"}
	}

	if req.Operation == "status" && device.ID == nil {
		return reply{State: "unlinked"}
	}
	if device.ID == nil && req.Operation != "pair" {
		if req.Operation == "unlink" {
			return reply{State: "unlinked"}
		}
		return reply{Error: "not-linked"}
	}
	client := whatsmeow.NewClient(device, nil)
	client.EnableAutoReconnect = req.Operation == "send" || req.Operation == "pair"
	client.UseRetryMessageStore = req.Operation == "send"
	defer client.Disconnect()
	if req.Operation == "pair" {
		if device.ID != nil {
			if client.ConnectContext(ctx) == nil && waitForLogin(ctx, client) {
				return reply{State: "linked"}
			}
			return reply{Error: "link-failed"}
		}
		return pair(ctx, client, req.Phone, encoder)
	}

	if err := client.ConnectContext(ctx); err != nil || !waitForLogin(ctx, client) {
		if client.Store.ID == nil {
			if req.Operation == "status" || req.Operation == "unlink" { return reply{State: "unlinked"} }
			return reply{Error: "not-linked"}
		}
		return reply{Error: "network"}
	}
	switch req.Operation {
	case "status":
		return reply{State: "linked"}
	case "send":
		sticker, audio, err := prepare(req)
		if err != nil {
			return reply{Error: err.Error()}
		}
		return sendToSelf(ctx, client, sticker, audio, req.DurationMs)
	case "unlink":
		if err := client.Logout(ctx); err != nil {
			return reply{Error: "network"}
		}
		return reply{State: "unlinked"}
	default:
		return reply{Error: "internal"}
	}
}

func waitForLogin(ctx context.Context, client *whatsmeow.Client) bool {
	ticker := time.NewTicker(100 * time.Millisecond)
	defer ticker.Stop()
	timer := time.NewTimer(12 * time.Second)
	defer timer.Stop()
	for !client.IsLoggedIn() {
		select {
		case <-ctx.Done():
			return false
		case <-timer.C:
			return false
		case <-ticker.C:
		}
	}
	return true
}

func pair(ctx context.Context, client *whatsmeow.Client, phone string, encoder *json.Encoder) reply {
	if !phonePattern.MatchString(phone) {
		return reply{Error: "invalid-phone"}
	}
	events, err := client.GetQRChannel(ctx)
	if err != nil || client.ConnectContext(ctx) != nil {
		return reply{Error: "network"}
	}
	var displayed bool
	for {
		select {
		case <-ctx.Done():
			return reply{Error: "expired"}
		case item, ok := <-events:
			if !ok {
				return reply{Error: "link-failed"}
			}
			switch item.Event {
			case "code":
				if displayed {
					continue
				}
				codeCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
				code, err := client.PairPhone(codeCtx, phone, true, whatsmeow.PairClientAndroid, "Chrome (Android)")
				cancel()
				if err != nil || code == "" {
					return reply{Error: "link-failed"}
				}
				if encoder.Encode(reply{State: "pending", Code: code}) != nil {
					return reply{Error: "internal"}
				}
				displayed = true
			case "success":
				// PairSuccess persists credentials before the post-pair login finishes.
				// Keep the socket alive through the server-requested reconnect.
				for !client.IsLoggedIn() {
					select {
					case <-ctx.Done():
						return reply{Error: "link-failed"}
					case <-time.After(200 * time.Millisecond):
					}
				}
				// Allow initial synchronization before the short-lived helper exits.
				select {
				case <-ctx.Done():
					return reply{Error: "link-failed"}
				case <-time.After(5 * time.Second):
				}
				if !client.IsLoggedIn() { return reply{Error: "link-failed"} }
				return reply{State: "linked"}
			case "timeout":
				return reply{Error: "expired"}
			default:
				return reply{Error: "link-failed"}
			}
		}
	}
}
