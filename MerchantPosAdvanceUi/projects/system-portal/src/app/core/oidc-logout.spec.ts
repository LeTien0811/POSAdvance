import { submitOidcLogout } from './oidc-logout';

describe('submitOidcLogout', () => {
  it('POST form /api/v1/auth/logout kèm CSRF token từ cookie', () => {
    const submitted: { action: string; method: string; csrf: string }[] = [];
    const fakeForm = {
      method: '', action: '', style: { display: '' },
      children: [] as { name: string; value: string }[],
      appendChild(child: { name: string; value: string }): void {
        this.children.push(child);
      },
      submit(): void {
        submitted.push({
          action: this.action, method: this.method,
          csrf: this.children[0]?.value ?? '',
        });
      },
    };
    const fakeDoc = {
      cookie: 'SESSION=abc; XSRF-TOKEN=token-123',
      createElement: (tag: string) => tag === 'form'
        ? fakeForm : { type: '', name: '', value: '' },
      body: { appendChild: (): void => undefined },
    } as unknown as Document;

    expect(submitOidcLogout(fakeDoc)).toBe(true);
    expect(submitted).toEqual([{
      action: '/api/v1/auth/logout', method: 'POST', csrf: 'token-123',
    }]);
  });

  it('không có CSRF token thì không redirect vòng lặp', () => {
    const fakeDoc = { cookie: '' } as unknown as Document;
    expect(submitOidcLogout(fakeDoc)).toBe(false);
  });
});
