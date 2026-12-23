import { SseParser } from './sse-parser';

describe('SseParser', () => {
  it('reads named events and joins their data lines', () => {
    const parser = new SseParser();

    expect(parser.push('event: message\ndata: {"a":1}\n\nevent:read\ndata:x\ndata:y\n\n')).toEqual([
      { event: 'message', data: '{"a":1}' },
      { event: 'read', data: 'x\ny' },
    ]);
  });

  it('keeps an event cut between chunks until its blank line', () => {
    const parser = new SseParser();

    expect(parser.push('event: unr')).toEqual([]);
    expect(parser.push('ead\r\ndata: {"unreadConversations":2}\r')).toEqual([]);
    expect(parser.push('\n\r\n')).toEqual([{ event: 'unread', data: '{"unreadConversations":2}' }]);
  });

  it('ignores comments, other fields and events without data', () => {
    const parser = new SseParser();

    expect(parser.push(':ping\n\nretry: 20000\nid: 4\nevent: nothing\n\ndata: plain\n\n')).toEqual([
      { event: 'message', data: 'plain' },
    ]);
  });
});
