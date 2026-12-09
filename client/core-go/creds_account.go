package main

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"log"
	"os"
	"strings"
	"time"
)

const (
	accountDefaultWorkersPerHash = 8
	accountMaxWorkersPerHash     = 10
	accountAuthTimeout           = 6 * time.Minute
)

var (
	turnCredsResultCh = make(chan string, 1)
	accountAuthSem    = make(chan struct{}, 1)
	groupWorkerLimit  = workersPerGroup
)

func applyAccountPlan(perHash, hashCount, requested int) int {
	if perHash <= 0 {
		perHash = accountDefaultWorkersPerHash
	}
	if perHash > accountMaxWorkersPerHash {
		perHash = accountMaxWorkersPerHash
	}
	groupWorkerLimit = perHash
	total := perHash * hashCount
	if requested > 0 && requested < total {
		total = requested
	}
	return min(total, maxRuntimeWorkers)
}

func drainTurnCredsResult() {
	select {
	case <-turnCredsResultCh:
	default:
	}
}

func pushTurnCredsResult(result string) {
	drainTurnCredsResult()
	select {
	case turnCredsResultCh <- result:
	default:
	}
}

func getVKCredsViaAccount(ctx context.Context, hash string) (*Credentials, error) {
	select {
	case accountAuthSem <- struct{}{}:
	case <-ctx.Done():
		return nil, ctx.Err()
	}
	defer func() { <-accountAuthSem }()

	drainTurnCredsResult()
	fmt.Printf("VK_AUTH_REQUIRED|%s\n", hash)
	os.Stdout.Sync()

	timeout := time.NewTimer(accountAuthTimeout)
	defer timeout.Stop()

	for {
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-timeout.C:
			return nil, fmt.Errorf("аккаунт VK: таймаут получения кредов")
		case result := <-turnCredsResultCh:
			if message, failed := strings.CutPrefix(result, "error:"); failed {
				return nil, fmt.Errorf("аккаунт VK: %s", message)
			}
			link, payload, found := strings.Cut(result, "|")
			if !found || link != hash {
				continue
			}
			creds, err := parseAccountCreds(payload)
			if err != nil {
				return nil, err
			}
			log.Printf("[ВК] Креды получены через аккаунт ✓")
			return creds, nil
		}
	}
}

func parseAccountCreds(payload string) (*Credentials, error) {
	raw, err := base64.StdEncoding.DecodeString(payload)
	if err != nil {
		return nil, fmt.Errorf("аккаунт VK: base64: %w", err)
	}
	var data struct {
		Username   string   `json:"username"`
		Credential string   `json:"credential"`
		URLs       []string `json:"urls"`
		Lifetime   int      `json:"lifetime"`
	}
	if err := json.Unmarshal(raw, &data); err != nil {
		return nil, fmt.Errorf("аккаунт VK: JSON: %w", err)
	}
	addrs := turnURLsToAddresses(data.URLs)
	if data.Username == "" || data.Credential == "" || len(addrs) == 0 {
		return nil, fmt.Errorf("аккаунт VK: неполные креды")
	}
	return &Credentials{User: data.Username, Pass: data.Credential, TurnURLs: addrs, Lifetime: data.Lifetime}, nil
}
