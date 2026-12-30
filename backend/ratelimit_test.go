package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/Khaledhassan12/Tune13/backend/config"
)

// A six-character code over 31 symbols is 887 million combinations. That is
// only a barrier if trying them costs something, and the two endpoints that
// answer "is there a party behind this code" — join and preview — had no
// per-address limit at all. Preview is the cheaper one to abuse: no token, no
// device slot, no body.
func TestJoinPartyIsRateLimitedPerAddress(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code := createPartyForTest(t, ts)

	for i := 0; i < config.JoinRatePerMinute; i++ {
		res := postJoin(t, ts.URL, code, i)
		res.Body.Close()
		if res.StatusCode == http.StatusTooManyRequests {
			t.Fatalf("join %d of %d was refused, before the allowance ran out", i+1, config.JoinRatePerMinute)
		}
	}

	res := postJoin(t, ts.URL, code, config.JoinRatePerMinute)
	defer res.Body.Close()
	if res.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("join %d from one address = %d, want 429", config.JoinRatePerMinute+1, res.StatusCode)
	}
	var body map[string]interface{}
	_ = json.NewDecoder(res.Body).Decode(&body)
	if body["error"] != "join_rate_limited" {
		t.Fatalf("refusal code = %v, want join_rate_limited", body["error"])
	}
}

func TestPreviewIsRateLimitedTighterThanJoin(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code := createPartyForTest(t, ts)

	if config.PreviewRatePerMinute >= config.JoinRatePerMinute {
		t.Fatalf("preview allowance %d is not tighter than join's %d", config.PreviewRatePerMinute, config.JoinRatePerMinute)
	}

	for i := 0; i < config.PreviewRatePerMinute; i++ {
		res, err := http.Get(fmt.Sprintf("%s/api/parties/%s/preview", ts.URL, code))
		if err != nil {
			t.Fatalf("preview %d: %v", i, err)
		}
		res.Body.Close()
		if res.StatusCode != http.StatusOK {
			t.Fatalf("preview %d = %d, want 200", i+1, res.StatusCode)
		}
	}

	res, err := http.Get(fmt.Sprintf("%s/api/parties/%s/preview", ts.URL, code))
	if err != nil {
		t.Fatalf("preview over the allowance: %v", err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusTooManyRequests {
		t.Fatalf("preview %d from one address = %d, want 429", config.PreviewRatePerMinute+1, res.StatusCode)
	}
}

// A party to join, created through the endpoint the app uses. Creation has its
// own allowance of two a minute, so this creates exactly one.
func createPartyForTest(t *testing.T, ts *httptest.Server) string {
	t.Helper()
	body, _ := json.Marshal(map[string]string{
		"userId":      "u_host",
		"deviceId":    "d_host",
		"displayName": "Host",
	})
	res, err := http.Post(ts.URL+"/api/parties", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatalf("create party: %v", err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusCreated {
		t.Fatalf("create party = %d, want 201", res.StatusCode)
	}
	var created map[string]interface{}
	if err := json.NewDecoder(res.Body).Decode(&created); err != nil {
		t.Fatalf("create party body: %v", err)
	}
	code, _ := created["code"].(string)
	if code == "" {
		t.Fatalf("create party returned no code")
	}
	return code
}

func postJoin(t *testing.T, base, code string, n int) *http.Response {
	t.Helper()
	body, _ := json.Marshal(map[string]string{
		"userId":      fmt.Sprintf("u_%d", n),
		"deviceId":    fmt.Sprintf("d_%d", n),
		"displayName": "Guest",
	})
	res, err := http.Post(fmt.Sprintf("%s/api/parties/%s/join", base, code), "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatalf("join %d: %v", n, err)
	}
	return res
}
