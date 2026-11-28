package main

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log"
	neturl "net/url"
	"strings"

	fhttp "github.com/bogdanfinn/fhttp"
	tlsclient "github.com/bogdanfinn/tls-client"
	"github.com/bogdanfinn/tls-client/profiles"
	"github.com/google/uuid"
)

const (
	vkCallsClientID   = "8093730"
	vkCallsAPIHost    = "api.vk.me"
	vkCallsAPIVersion = "5.276"
	vkCallsOKAppKey   = "CGMMEJLGDIHBABABA"
	vkCallsUserAgent  = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36"
)

type vkCallsCaptchaError struct{ Step string }

func (e *vkCallsCaptchaError) Error() string {
	return "vkcalls: " + e.Step + ": требуется капча"
}

func vkCallsStr(resp map[string]interface{}, keys ...string) (string, error) {
	var cur interface{} = resp
	for _, k := range keys {
		m, ok := cur.(map[string]interface{})
		if !ok {
			return "", fmt.Errorf("нет ключа %q", k)
		}
		cur = m[k]
	}
	s, ok := cur.(string)
	if !ok || s == "" {
		return "", fmt.Errorf("пустая строка в %s", strings.Join(keys, "."))
	}
	return s, nil
}

func vkCallsAPIError(step string, resp map[string]interface{}) error {
	errObj, ok := resp["error"].(map[string]interface{})
	if !ok {
		return nil
	}
	code, _ := errObj["error_code"].(float64)
	msg, _ := errObj["error_msg"].(string)
	if code == 14 {
		return &vkCallsCaptchaError{Step: step}
	}
	return fmt.Errorf("vkcalls: %s: error_code=%.0f %s", step, code, msg)
}

func getVKCredsViaVKCalls(ctx context.Context, hash string) (*Credentials, error) {
	client, err := tlsclient.NewHttpClient(
		tlsclient.NewNoopLogger(),
		tlsclient.WithTimeoutSeconds(20),
		tlsclient.WithClientProfile(profiles.Chrome_146),
		tlsclient.WithCookieJar(tlsclient.NewCookieJar()),
	)
	if err != nil {
		return nil, fmt.Errorf("vkcalls: tls-client: %w", err)
	}

	deviceID := uuid.New().String()
	name := generateName()
	linkEnc := neturl.QueryEscape("https://vk.com/call/join/" + hash)
	nameEnc := neturl.QueryEscape(name)

	do := func(step, url string) (map[string]interface{}, error) {
		req, err := fhttp.NewRequestWithContext(ctx, "POST", url, bytes.NewReader(nil))
		if err != nil {
			return nil, fmt.Errorf("vkcalls: %s: %w", step, err)
		}
		req.Header.Set("User-Agent", vkCallsUserAgent)
		req.Header.Set("Accept", "*/*")
		req.Header.Set("Accept-Language", "en-GB,en;q=0.9")
		resp, err := client.Do(req)
		if err != nil {
			return nil, fmt.Errorf("vkcalls: %s: %w", step, err)
		}
		defer resp.Body.Close()
		body, err := io.ReadAll(resp.Body)
		if err != nil {
			return nil, fmt.Errorf("vkcalls: %s: чтение ответа: %w", step, err)
		}
		var out map[string]interface{}
		if err := json.Unmarshal(body, &out); err != nil {
			return nil, fmt.Errorf("vkcalls: %s: не JSON: %w", step, err)
		}
		return out, nil
	}

	r, err := do("auth.getAnonymToken", fmt.Sprintf(
		"https://%s/method/auth.getAnonymToken?v=%s&client_id=%s&link=%s&device_id=%s&anonymName=%s&lang=en",
		vkCallsAPIHost, vkCallsAPIVersion, vkCallsClientID, linkEnc, deviceID, nameEnc))
	if err != nil {
		return nil, err
	}
	if apiErr := vkCallsAPIError("шаг 1", r); apiErr != nil {
		return nil, apiErr
	}
	anonToken, err := vkCallsStr(r, "response", "token")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 1: %w", err)
	}
	anonEnc := neturl.QueryEscape(anonToken)

	r, err = do("messages.getCallPreview", fmt.Sprintf(
		"https://%s/method/messages.getCallPreview?v=%s&anonymous_token=%s&device_id=%s&extended=1&fields=first_name,last_name,photo_200&lang=en&link=%s",
		vkCallsAPIHost, vkCallsAPIVersion, anonEnc, deviceID, linkEnc))
	if err != nil {
		return nil, err
	}
	if apiErr := vkCallsAPIError("шаг 2", r); apiErr != nil {
		return nil, apiErr
	}
	respObj, _ := r["response"].(map[string]interface{})
	userID, ok := respObj["user_id"].(float64)
	if !ok {
		return nil, fmt.Errorf("vkcalls: шаг 2: нет user_id")
	}
	secret, err := vkCallsStr(r, "response", "secret")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 2: %w", err)
	}

	r, err = do("messages.getAnonymCallToken", fmt.Sprintf(
		"https://%s/method/messages.getAnonymCallToken?v=%s&anonymous_token=%s&device_id=%s&link=%s&name=%s&user_id=%.0f&secret=%s&lang=en",
		vkCallsAPIHost, vkCallsAPIVersion, anonEnc, deviceID, linkEnc, nameEnc, userID, neturl.QueryEscape(secret)))
	if err != nil {
		return nil, err
	}
	if apiErr := vkCallsAPIError("шаг 3", r); apiErr != nil {
		return nil, apiErr
	}
	okAnonToken, err := vkCallsStr(r, "response", "token")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 3: %w", err)
	}

	r, err = do("auth.anonymLogin", "https://calls.okcdn.ru/fb.do?session_data="+
		neturl.QueryEscape(fmt.Sprintf(`{"version":2,"device_id":"%s","client_version":"1.0.1"}`, uuid.New().String()))+
		"&method=auth.anonymLogin&format=JSON&application_key="+vkCallsOKAppKey)
	if err != nil {
		return nil, err
	}
	sessionKey, err := vkCallsStr(r, "session_key")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 4: %w", err)
	}

	r, err = do("vchat.joinConversationByLink", fmt.Sprintf(
		"https://calls.okcdn.ru/fb.do?joinLink=%s&isVideo=false&protocolVersion=5&anonymToken=%s&method=vchat.joinConversationByLink&format=JSON&application_key=%s&session_key=%s",
		hash, okAnonToken, vkCallsOKAppKey, sessionKey))
	if err != nil {
		return nil, err
	}
	if code, _ := r["error_code"].(float64); code != 0 {
		msg, _ := r["error_msg"].(string)
		return nil, fmt.Errorf("vkcalls: шаг 5: error_code=%.0f %s", code, msg)
	}

	user, err := vkCallsStr(r, "turn_server", "username")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 5: %w", err)
	}
	pass, err := vkCallsStr(r, "turn_server", "credential")
	if err != nil {
		return nil, fmt.Errorf("vkcalls: шаг 5: %w", err)
	}
	ts, _ := r["turn_server"].(map[string]interface{})
	var urls []string
	if raw, ok := ts["urls"].([]interface{}); ok {
		for _, u := range raw {
			if s, ok := u.(string); ok {
				urls = append(urls, s)
			}
		}
	}
	addrs := turnURLsToAddresses(urls)
	if len(addrs) == 0 {
		return nil, fmt.Errorf("vkcalls: шаг 5: нет TURN urls")
	}
	lifetime, _ := ts["lifetime"].(float64)

	log.Printf("[ВК] Креды получены через «Звонок» ✓")
	return &Credentials{User: user, Pass: pass, TurnURLs: addrs, Lifetime: int(lifetime)}, nil
}

func turnURLsToAddresses(urls []string) []string {
	var out []string
	for _, u := range urls {
		clean := strings.Split(strings.TrimSpace(u), "?")[0]
		addr := strings.TrimPrefix(strings.TrimPrefix(clean, "turn:"), "turns:")
		if addr != "" {
			out = append(out, addr)
		}
	}
	return out
}

