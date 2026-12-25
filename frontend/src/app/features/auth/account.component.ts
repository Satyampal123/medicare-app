import { Component, inject } from '@angular/core';
import { AuthService } from './auth.service';

@Component({
  standalone: true,
  template: `
    @if (auth.current(); as session) {
      <p class="eyebrow">{{ session.user.role }} ACCOUNT</p>
      <h1>Welcome, {{ session.user.name }}</h1>
      <p>{{ session.user.email }}</p>
      <button (click)="signOut()">Sign out</button>
    }
  `
})
export class AccountComponent {
  readonly auth = inject(AuthService);
  signOut() {
    this.auth.logout().subscribe({ error: () => {
      window.alert('Signed out here. Other sessions may remain active until their tokens expire.');
    }});
  }
}
