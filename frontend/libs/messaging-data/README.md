# @soukly/messaging-data

Front-end access to messaging-service (CHAT-02, CHAT-04), shared by the shell (badge of the header and bottom bar) and `mfe-account` (the messages pages, CHAT-04). It is a federation singleton, so one stream serves every remote.

| Export                                         | Role                                                                                                                                                                                                                                                                        |
| ---------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `LiveConversations`                            | `events`: `message`, `read`, `unread` from `GET /api/conversations/stream`, and `resync` when events may have been missed (reload what is shown). `status`: `off`, `connecting`, `live`, `polling`. Opens the stream while subscribed and signed in; closes it at sign-out. |
| `ConversationsApi`                             | the REST API of the conversations: `start` (from a listing), `inbox(box, cursor)`, `get`, `messages(id, cursor)`, `send`, `markRead`, `unreadCount`                                                                                                                         |
| `UnreadConversations`                          | `count`: the badge of "Messages", loaded at sign-in, kept by the stream, reloaded after `resync` or `reload()`; `start()` once from the header and the bottom bar                                                                                                           |
| `sendErrorOf`, `MESSAGE_MAX_LENGTH`            | why a message was refused (`limit` with the minutes to wait, `listing-not-online`, `own-listing`, `unexpected`), and the 2,000-character limit                                                                                                                              |
| `LiveEvent`, `MessageView`, `ConversationView` | models                                                                                                                                                                                                                                                                      |
| `SseParser`                                    | incremental `text/event-stream` parser                                                                                                                                                                                                                                      |
| `LIVE_FETCH`, `LIVE_TIMING`, `LIVE_STREAM_URL` | the `fetch` used (faked in tests), the waits, the stream path                                                                                                                                                                                                               |

The stream is read with `fetch` so that the access token goes in `Authorization`, like every API call (`EventSource` cannot send headers). When it ends or fails, the client reconnects after 1 s, doubling up to 30 s (plus up to 20 % jitter); a `401` renews the session once, and the stream stops if that fails. After 3 failures in a row, `resync` is also emitted every 20 s (polling) until the stream works again.

```bash
pnpm nx test messaging-data
pnpm nx lint messaging-data
```
