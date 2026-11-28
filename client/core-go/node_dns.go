package main

import (
	"context"
	"fmt"
	"log"
	"net"
	"strconv"
	"strings"
	"time"
)

// resolvePeerAddr каждый раз сначала спрашивает DNS. Последний известный IP
// (fallbackIP) берётся, только если домен не разрешился.
func resolvePeerAddr(endpoint, dnsServers, fallbackIP string) (*net.UDPAddr, error) {
	host, port, err := net.SplitHostPort(endpoint)
	if err != nil {
		return nil, err
	}
	if net.ParseIP(host) != nil {
		return net.ResolveUDPAddr("udp", endpoint)
	}

	addr, err := lookupPeerAddr(host, port, endpoint, dnsServers)
	if err == nil {
		log.Printf("[NODE-IP] host=%s ip=%s", host, addr.IP)
		return addr, nil
	}
	ip := net.ParseIP(strings.TrimSpace(fallbackIP))
	if ip == nil {
		return nil, err
	}
	portNum, perr := strconv.Atoi(port)
	if perr != nil {
		return nil, fmt.Errorf("порт ноды: %w", perr)
	}
	log.Printf("[NODE-DNS] %s не разрешился, использую последний известный IP %s", host, ip)
	return &net.UDPAddr{IP: ip, Port: portNum}, nil
}

func lookupPeerAddr(host, port, endpoint, dnsServers string) (*net.UDPAddr, error) {
	server := strings.TrimSpace(strings.Split(dnsServers, ",")[0])
	if server == "" {
		return net.ResolveUDPAddr("udp", endpoint)
	}

	dnsAddr := net.JoinHostPort(server, "53")
	resolver := &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, _, _ string) (net.Conn, error) {
			d := &net.Dialer{Timeout: 3 * time.Second}
			return d.DialContext(ctx, "udp", dnsAddr)
		},
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	ips, err := resolver.LookupIP(ctx, "ip4", host)
	if err != nil || len(ips) == 0 {
		log.Printf("[NODE-DNS] %s через %s не разрешился, использую системный DNS: %v", host, dnsAddr, err)
		return net.ResolveUDPAddr("udp", endpoint)
	}
	portNum, err := strconv.Atoi(port)
	if err != nil {
		return nil, fmt.Errorf("порт ноды: %w", err)
	}
	return &net.UDPAddr{IP: ips[0], Port: portNum}, nil
}
