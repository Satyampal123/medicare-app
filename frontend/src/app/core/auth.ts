import { inject } from '@angular/core';
import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { CanActivateFn, Router } from '@angular/router';
import { tap } from 'rxjs';
import { AuthService, Role } from '../features/auth/auth.service';

export const jwtInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith('/api/v1/') || /^\/api\/v1\/auth\/(login|register)$/.test(request.url)) {
    return next(request);
  }
  const auth = inject(AuthService);
  const session = auth.current();
  if (!session) return next(request);
  const headers = { Authorization: 'Bearer ' + session.accessToken };
  return next(request.clone({ setHeaders: headers })).pipe(tap({
    error: (error: HttpErrorResponse) => {
      if (error.status === 401 && session === auth.current()) auth.clear();
    }
  }));
};

export const requireRole = (role: Role): CanActivateFn => () => {
  const session = inject(AuthService).current();
  const router = inject(Router);
  if (!session) return router.parseUrl(role === 'ADMIN' ? '/admin/login' : '/login');
  return session.user.role === role || router.parseUrl(role === 'ADMIN' ? '/account' : '/admin');
};
