# eSIM MiniLPA Remote WebSocket protocol

This document records the client protocol implemented by eSIM MiniLPA. The compatible server and deployment package are still in development.

The `/MiniLPA/` path, message envelope, pair marker, and timeout values are defined in the shared `remote-protocol` Gradle module, used by both the desktop and Android clients.

[Русская версия](remote-protocol_ru.md)

## Connection

The client opens `/MiniLPA/` over WebSocket. The Settings panel builds either `wss://<host>:<port>/MiniLPA/` or, when TLS is explicitly disabled, `ws://<host>:<port>/MiniLPA/`. WSS is the default. The client uses a 10 second connection timeout and a 15 second WebSocket request timeout.

Do not use plain WS across an untrusted network. TLS protects transport; the current wire protocol does not carry a user identity or bearer token.

## Message envelope

Messages are UTF-8 JSON text frames with three fields:

```json
{
  "type": "execute",
  "data": ["version"],
  "id": "a UUID"
}
```

`type` is `pair`, `execute`, or `error`. `id` is a UUID string. A response to an `execute` request must copy its `id`, so concurrent requests can be matched to the correct caller.

## Pair marker

Immediately after the WebSocket opens, the client sends a `pair` message whose `data` is the integer `10`. This is a protocol marker used by the current client; it is not authentication. The client currently ignores `pair` responses.

## Execute and response

An `execute` message carries an array of `lpac` command arguments. For example:

```json
{
  "type": "execute",
  "data": ["version"],
  "id": "a UUID"
}
```

The server executes the command against the selected eUICC backend and returns an `execute` message with the same `id`. Its `data` is an `LPACIO` JSON object using the existing `type` and `payload` format. The client checks the LPA result code and returns the payload data to the UI.

A failed remote operation can be returned as an `error` message with the matching request `id` and a JSON `data` value describing the failure. An unknown or closed request ID is ignored by the client.

## Server requirements

- Keep each WebSocket session scoped to its authenticated or selected eUICC context.
- Preserve request IDs and return a response for every accepted `execute` request.
- Support concurrent requests without mixing their responses.
- Close sessions cleanly and avoid logging activation codes, matching IDs, confirmation codes, or full eUICC identifiers.
- Deploy TLS and define server-side access control before exposing the service outside a trusted local network.

## Current limitations

The client does not yet provide credentials, certificate pinning, a pairing-secret flow, or an in-app server implementation. The `pair: 10` marker is not a security boundary. The planned server is an optional mode inside the main desktop app and must authenticate clients before any profile operation.
