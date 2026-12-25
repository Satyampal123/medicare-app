import { Routes } from '@angular/router';
import { requireRole } from './core/auth';

const login = () => import('./features/auth/login.component').then(m => m.LoginComponent);
const account = () => import('./features/auth/account.component').then(m => m.AccountComponent);

export const routes: Routes = [
  { path: 'login', loadComponent: login },
  { path: 'admin/login', loadComponent: login, data: { admin: true } },
  { path: 'register', loadComponent: () => import('./features/auth/register.component').then(m => m.RegisterComponent) },
  { path: 'account', canActivate: [requireRole('CUSTOMER')], loadComponent: account },
  { path: 'admin', canActivate: [requireRole('ADMIN')], loadComponent: account },
  { path: '**', redirectTo: 'login' }
];
