package events

import "sync"

type ChangeEvent struct {
	Resource string  `json:"resource"`
	Tabs     []Tab   `json:"tabs,omitempty"`
	LawNo    *string `json:"lawNo,omitempty"`
	ClientID *string `json:"clientId"`
}

type Tab struct {
	LawID string `json:"lawId"`
	Title string `json:"title"`
}

// Bus is a process-local fan-out. This app runs as one process; if that ever
// changes, replace the channel fan-out with a broker rather than sharing a
// mutex across processes.
type Bus struct {
	mu   sync.RWMutex
	subs map[chan ChangeEvent]struct{}
}

func NewBus() *Bus {
	return &Bus{subs: make(map[chan ChangeEvent]struct{})}
}

func (b *Bus) Subscribe() (<-chan ChangeEvent, func()) {
	ch := make(chan ChangeEvent, 32)
	b.mu.Lock()
	b.subs[ch] = struct{}{}
	b.mu.Unlock()
	cancel := func() {
		b.mu.Lock()
		if _, ok := b.subs[ch]; ok {
			delete(b.subs, ch)
			close(ch)
		}
		b.mu.Unlock()
	}
	return ch, cancel
}

func (b *Bus) Publish(ev ChangeEvent) {
	b.mu.RLock()
	defer b.mu.RUnlock()
	for ch := range b.subs {
		select {
		case ch <- ev:
		default:
			// A slow/dead SSE client must not block a write request. The next
			// reconnect will re-read the authoritative state.
		}
	}
}

func StrPtr(s string) *string { return &s }
