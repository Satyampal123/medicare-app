import { Component, inject } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from './auth.service';
import { emailRules, nonBlank, passwordLimit } from './form';

@Component({
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './login.component.html'
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  readonly admin = !!this.route.snapshot.data['admin'];
  readonly registered = this.route.snapshot.queryParamMap.get('registered') === '1';
  readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', emailRules],
    password: ['', [Validators.required, nonBlank, passwordLimit]]
  });
  busy = false;
  error = '';

  submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy) return;
    this.busy = true;
    this.error = '';
    this.auth.login(this.form.getRawValue()).subscribe({
      next: ({ user }) => void this.router.navigateByUrl(user.role === 'ADMIN' ? '/admin' : '/account'),
      error: err => {
        this.busy = false;
        this.error = err.status === 401 ? 'Email or password is incorrect.' : 'Could not sign in. Please try again.';
      }
    });
  }
}
