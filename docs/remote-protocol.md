# eSIM MiniLPA Remote protocol

This document describes the authenticated WebSocket protocol shared by the desktop and Android clients. The desktop application can optionally host the service from its **Backend** settings. The service listens on `127.0.0.1`; use a TLS reverse proxy for remote access. The service itself does not expose a public network listener or terminate TLS.

[Русская версия](remote-protocol_ru.md)

## Connection and authentication

Clients connect to `/MiniLPA/`. Desktop can use `wss://` (default) or `ws://` when explicitly selected. Android requires `wss://`. Both clients bound WebSocket establishment to 10 seconds and pairing/command responses to 15 seconds. On each server start, the desktop app generates a new 256-bit bearer token. The user must copy that token into each client. Stopping the service invalidates it; restarting creates a different token. The server does not save the token in settings.

Immediately after connecting, a client sends a `pair` envelope. Its `data` is an object containing `protocolVersion` and `token`:

```json
{
  "type": "pair",
  "data": { "protocolVersion": 1, "token": "<server token>" },
  "id": "a UUID"
}
```

The server replies with a `pair` envelope using the same `id` and `data` containing `protocolVersion` and `authenticated`. Commands are rejected until pairing succeeds. Failed or unsupported pairing is followed by connection closure. Authentication is a bearer-token check; protect the token and use TLS across every untrusted network.

## Commands

Every envelope must include a UUID `id`. Authenticated `execute` messages carry a non-empty array of string `lpac` command arguments; malformed arrays and frames without a valid id are rejected by the shared protocol decoder. For example:

```json
{
  "type": "execute",
  "data": ["version"],
  "id": "a UUID"
}
```

The server returns an `execute` envelope with the same `id`. Its `data` is an `LPACIO` object with the existing `type` and `payload` structure. Errors use an `error` envelope with the matching `id`. The desktop server serializes LPA operations to prevent simultaneous commands from using the same local `lpac` process context.

Messages are UTF-8 JSON text frames. Frames larger than 65,536 bytes are rejected using a limit defined in the shared `remote-protocol` Gradle module. The same module validates envelope ids and execute argument shape for both clients and the desktop server.

## Security and deployment

- The desktop service binds only to `127.0.0.1` and is opt-in. It stops when the user stops it or exits the app.
- Put a TLS reverse proxy on the same host in front of the loopback listener, or connect a separate proxy to it through a protected tunnel. Do not expose the listener directly or send the bearer token over plain WS on an untrusted network.
- The token is generated in memory and is not logged. The desktop client stores its configured token with the other local settings; Android encrypts it with an AES-GCM key held by Android Keystore.
- Logs avoid recording command arguments, LPA output, activation data, EID, or ICCID.
- The protocol authenticates possession of a shared token; it does not provide user accounts, token rotation without restarting, or certificate pinning.

The optional Remote server is part of the main desktop app. It is not a separate server application.

### Nginx example

Place this location inside the TLS-enabled `server` block for the public hostname. Replace `remote.example.com` and configure a valid certificate in that server block. The proxy must run on the desktop host, or `127.0.0.1:8081` must be reached through a protected tunnel. The app's default listener port is `8081` and can be changed in Backend settings.

```nginx
location /MiniLPA/ {
    proxy_pass http://127.0.0.1:8081;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header Host $host;
    proxy_read_timeout 90s;
}
```
