import { socialLoginUrl } from './socialLogin';

describe('socialLoginUrl', () => {
  it('starts an ordinary login', () => {
    expect(socialLoginUrl('google')).toMatch(/\/oauth2\/authorization\/google$/);
  });

  it('carries the request of the application the user is on the way to', () => {
    const url = new URL(socialLoginUrl('github', 'client_id=acme&scope=openid+email'));
    expect(url.searchParams.get('request')).toBe('client_id=acme&scope=openid+email');
  });
});
