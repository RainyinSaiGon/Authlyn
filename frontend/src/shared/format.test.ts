import { describeUserAgent, formatRelative, formatUtcDay, userLabel } from './format';

const NOW = Date.parse('2026-12-26T12:00:00Z');

test.each([
  ['2026-12-26T11:59:30Z', 'just now'],
  ['2026-12-26T11:55:00Z', '5 min. ago'],
  ['2026-12-26T09:00:00Z', '3 hr. ago'],
  ['2026-12-25T11:00:00Z', 'yesterday'],
])('formatRelative(%s) is "%s"', (iso, expected) => {
  expect(formatRelative(iso, NOW)).toBe(expected);
});

test.each([
  ['Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36', 'Chrome · macOS'],
  ['Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36 Edg/140.0.0.0', 'Edge · Windows'],
  ['Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1', 'Safari · iOS'],
  ['Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0', 'Firefox · Linux'],
  ['curl/8.5.0', 'Unknown browser'],
  [null, 'Not recorded'],
])('describeUserAgent(%s)', (userAgent, expected) => {
  expect(describeUserAgent(userAgent)).toBe(expected);
});

test('formatUtcDay keeps the UTC day whatever the local time zone', () => {
  expect(formatUtcDay('2026-12-26')).toBe('26 Dec');
});

test('userLabel falls back from name to email to a placeholder', () => {
  expect(userLabel({ displayName: 'Maya', email: 'm@x.dev' })).toBe('Maya');
  expect(userLabel({ displayName: null, email: 'm@x.dev' })).toBe('m@x.dev');
  expect(userLabel({ displayName: null, email: '' })).toBe('No name or email');
});
