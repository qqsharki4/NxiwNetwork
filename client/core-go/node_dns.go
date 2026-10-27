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

func resolvePeerAddr(endpoint, dnsServers string) (*net.UDPAddr, error) {
	host, port, err := net.SplitHostPort(endpoint)
	if err != nil {
		return nil, err
	}
	server := strings.TrimSpace(strings.Split(dnsServers, ",")[0])
	if net.ParseIP(host) != nil || server == "" {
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
