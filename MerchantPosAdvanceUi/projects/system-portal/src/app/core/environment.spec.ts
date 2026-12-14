import { resolveSameOriginBaseUrl } from './environment';

describe('resolveSameOriginBaseUrl (Cloud Same-origin BFF contract)', () => {
  it('returns unconfigured when empty or whitespace', () => {
    expect(resolveSameOriginBaseUrl('')).toEqual({ configured: false, baseUrl: '' });
    expect(resolveSameOriginBaseUrl('   ')).toEqual({ configured: false, baseUrl: '' });
  });

  it('resolves "same-origin" and "/" to configured relative URL (empty baseUrl)', () => {
    expect(resolveSameOriginBaseUrl('same-origin')).toEqual({ configured: true, baseUrl: '' });
    expect(resolveSameOriginBaseUrl('/')).toEqual({ configured: true, baseUrl: '' });
  });

  it('normalizes explicit Cloud HTTPS origins without trailing slash', () => {
    expect(resolveSameOriginBaseUrl('https://admin-banhangso.duckdns.org/')).toEqual({
      configured: true,
      baseUrl: 'https://admin-banhangso.duckdns.org',
    });
  });
});
