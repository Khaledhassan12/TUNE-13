package main

import (
	"bytes"
	"net/http"
	"strings"
	"testing"

	"github.com/Khaledhassan12/Tune13/backend/config"
	"github.com/Khaledhassan12/Tune13/backend/party"
)

// inviteBody gets the page and returns its status, the Retry-After header and
// the bytes, which is everything the invite checks need.
func inviteBody(t *testing.T, url string) (int, string, string) {
	t.Helper()
	res, err := http.Get(url)
	if err != nil {
		t.Fatalf("GET %s failed: %v", url, err)
	}
	defer res.Body.Close()
	buf := new(bytes.Buffer)
	_, _ = buf.ReadFrom(res.Body)
	return res.StatusCode, res.Header.Get("Retry-After"), buf.String()
}

// The invite page answers the preview's question - is there a party behind this
// code - and answers more of it: the member count and the title and artist of
// what is playing. It had no limiter at all, so a script could walk the code
// space as fast as the server would answer and every hit told it what somebody
// was listening to, while the preview was capped at twelve a minute.
//
// This walks one address past the allowance and holds three things down: the
// refusal is a 429, it does not confirm whether the code exists, and it does not
// leak the song the page exists to show.
func TestInviteLandingSpendsAPerAddressAllowance(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()

	p, err := store.Create()
	if err != nil {
		t.Fatalf("Party creation failed: %v", err)
	}
	t.Cleanup(func() { store.Drop(p.Code) })

	// A song with a title nobody would confuse with the page's own words, so a
	// refusal that leaked it cannot pass by accident.
	const songTitle = "Song Nobody Should See"
	const songArtist = "Hidden Artist"
	p.Lock()
	if p.Playback == nil {
		p.Playback = party.NewPlaybackState()
	}
	p.Playback.Track = &party.Track{VideoId: "dQw4w9WgXcQ", Title: songTitle, Artist: songArtist}
	p.Unlock()

	// A real invite, opened once, still renders the party and what is playing.
	status, _, body := inviteBody(t, ts.URL+"/invite/"+p.Code)
	if status != http.StatusOK {
		t.Fatalf("first open of a real invite: status %d, want 200", status)
	}
	if !strings.Contains(body, p.Code) {
		t.Fatalf("the first open should name the party %s", p.Code)
	}
	if !strings.Contains(body, songTitle) {
		t.Fatalf("the first open should show what is playing")
	}

	// The rest of the allowance, from the same address.
	for i := 1; i < config.InviteRatePerMinute; i++ {
		if status, _, _ := inviteBody(t, ts.URL+"/invite/"+p.Code); status != http.StatusOK {
			t.Fatalf("open %d of %d from one address: status %d, want 200",
				i+1, config.InviteRatePerMinute, status)
		}
	}

	// One past it.
	status, retryAfter, refused := inviteBody(t, ts.URL+"/invite/"+p.Code)
	if status != http.StatusTooManyRequests {
		t.Fatalf("open %d in a minute: status %d, want 429", config.InviteRatePerMinute+1, status)
	}
	if retryAfter == "" {
		t.Fatalf("the refusal should say when to come back, Retry-After is empty")
	}
	if strings.Contains(refused, songTitle) || strings.Contains(refused, songArtist) {
		t.Fatalf("the refusal leaked what the party is playing")
	}
	if strings.Contains(refused, "Party Not Found") || strings.Contains(refused, "Join the Music Party") {
		t.Fatalf("the refusal says whether the party exists, which is what the limit is for")
	}
}
