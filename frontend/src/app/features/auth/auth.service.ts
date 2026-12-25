import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { finalize, tap } from 'rxjs';

export type Role = 'ADMIN' | 'CUSTOMER';
interface Profile { id: number; name: string; email: string; role: Role }
interface Credentials { email: string; password: string }
interface Access { accessToken: string; expiresAt: string; user: Profile }

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly access = signal<Access | null>(null);
  private timer?: ReturnType<typeof setTimeout>;
  private readonly url = '/api/v1/auth';

  register(input: Credentials & { name: string }) {
    return this.http.post<Profile>(this.url + '/register', input);
  }

  login(input: Credentials) {
    return this.http.post<Access>(this.url + '/login', input).pipe(tap(result => {
      clearTimeout(this.timer);
      this.access.set(result);
      this.timer = setTimeout(() => this.clear(), Math.max(0, Date.parse(result.expiresAt) - Date.now()));
    }));
  }

  current() {
    const result = this.access();
    return result && Date.parse(result.expiresAt) > Date.now() ? result : null;
  }

  logout() {
    return this.http.post<void>(this.url + '/logout', {}).pipe(finalize(() => this.clear()));
  }

  clear() {
    clearTimeout(this.timer);
    this.access.set(null);
    void this.router.navigateByUrl('/login');
  }
}
