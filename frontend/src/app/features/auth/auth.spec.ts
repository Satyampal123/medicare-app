import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, provideRouter } from '@angular/router';
import { jwtInterceptor, requireRole } from '../../core/auth';
import { LoginComponent } from './login.component';
import { RegisterComponent } from './register.component';

describe('Authentication', () => {
  let http: HttpTestingController;
  let navigate: jasmine.Spy;
  const credentials = { email: 'test@example.test', password: 'a synthetic passphrase' };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [LoginComponent, RegisterComponent],
      providers: [provideRouter([]), provideHttpClient(withInterceptors([jwtInterceptor])), provideHttpClientTesting()]
    });
    http = TestBed.inject(HttpTestingController);
    navigate = spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);
  });
  afterEach(() => http.verify());

  it('rejects missing login details without posting', () => {
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
    fixture.nativeElement.querySelector('button').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[role=alert]').length).toBe(2);
  });

  it('validates registration fields and the UTF-8 byte limit', () => {
    const page = TestBed.createComponent(RegisterComponent).componentInstance;
    page.form.setValue({ name: ' ', email: 'bad', password: 'short' });
    for (const control of Object.values(page.form.controls)) expect(control.invalid).toBeTrue();
    page.form.setValue({ ...credentials, name: 'Test', password: 'é'.repeat(37) });
    expect(page.form.invalid).toBeTrue();
    page.submit();
  });

  it('posts a customer registration and follows the sign-in link', () => {
    const fixture = TestBed.createComponent(RegisterComponent);
    fixture.detectChanges();
    const input = { ...credentials, name: 'Test' };
    fixture.componentInstance.form.setValue(input);
    fixture.nativeElement.querySelector('button').click();
    const req = http.expectOne('/api/v1/auth/register');
    expect(req.request.body).toEqual(input);
    req.flush({}, { status: 201, statusText: 'Created' });
    expect(navigate).toHaveBeenCalledWith('/login?registered=1');
  });

  it('shows a retryable login error', () => {
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
    fixture.componentInstance.form.setValue(credentials);
    fixture.componentInstance.submit();
    http.expectOne('/api/v1/auth/login').flush({}, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('incorrect');
    expect(fixture.componentInstance.busy).toBeFalse();
  });

  for (const role of ['CUSTOMER', 'ADMIN']) {
    it('routes ' + role + ' and limits bearer headers to the API', () => {
      const guard = () => TestBed.runInInjectionContext(() =>
        requireRole('ADMIN')({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot));
      expect(String(guard())).toBe('/admin/login');
      const page = TestBed.createComponent(LoginComponent).componentInstance;
      page.form.setValue(credentials);
      page.submit();
      const req = http.expectOne('/api/v1/auth/login');
      expect(req.request.body).toEqual(credentials);
      req.flush({ accessToken: 'test', user: { role }, expiresAt: new Date(Date.now()+60000).toISOString() });
      expect(navigate).toHaveBeenCalledWith(role === 'ADMIN' ? '/admin' : '/account');
      expect(String(guard())).toBe(role === 'ADMIN' ? 'true' : '/account');
      const client = TestBed.inject(HttpClient);
      client.get('https://example.test/').subscribe();
      const external = http.expectOne('https://example.test/');
      expect(external.request.headers.has('Authorization')).toBeFalse();
      external.flush({});
      client.get('/api/v1/auth/me').subscribe({ error: () => {} });
      const me = http.expectOne('/api/v1/auth/me');
      expect(me.request.headers.get('Authorization')).toBe('Bearer test');
      me.flush({}, {status:401, statusText:'Unauthorized'});
      expect(String(guard())).toBe('/admin/login');
    });
  }
});
