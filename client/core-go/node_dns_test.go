package main

import "testing"

func TestResolvePeerAddrFallback(t *testing.T) {
	addr, err := resolvePeerAddr("nxiw-test.invalid:56000", "", "203.0.113.7")
	if err != nil {
		t.Fatalf("при недоступном DNS должен использоваться последний IP: %v", err)
	}
	if addr.IP.String() != "203.0.113.7" || addr.Port != 56000 {
		t.Fatalf("неверный адрес из fallback: %v", addr)
	}

	if _, err := resolvePeerAddr("nxiw-test.invalid:56000", "", ""); err == nil {
		t.Fatal("без fallback ошибка DNS должна возвращаться")
	}
	if _, err := resolvePeerAddr("nxiw-test.invalid:56000", "", "не-ip"); err == nil {
		t.Fatal("некорректный fallback игнорируется")
	}

	addr, err = resolvePeerAddr("198.51.100.9:56001", "", "203.0.113.7")
	if err != nil || addr.IP.String() != "198.51.100.9" || addr.Port != 56001 {
		t.Fatalf("IP-адрес ноды fallback не затрагивает: %v %v", addr, err)
	}

	addr, err = resolvePeerAddr("localhost:56002", "", "203.0.113.7")
	if err != nil || addr.IP.String() == "203.0.113.7" {
		t.Fatalf("при работающем DNS приоритет у ответа DNS: %v %v", addr, err)
	}
}
