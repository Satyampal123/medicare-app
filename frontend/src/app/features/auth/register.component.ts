import { Component, inject } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from './auth.service';
import { emailRules, nonBlank, passwordLimit } from './form';

@Component({
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './register.component.html'
})
export class RegisterComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, nonBlank, Validators.maxLength(100)]],
    email: ['', emailRules],
    password: ['', [Validators.required, nonBlank, Validators.minLength(15), passwordLimit]]
  });
  busy = false;
  error = '';

  submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy) return;
    this.busy = true;
    this.error = '';
    this.auth.register(this.form.getRawValue()).subscribe({
      next: () => void this.router.navigateByUrl('/login?registered=1'),
      error: err => {
        this.busy = false;
        this.error = err.status === 409 ? 'This email is already registered.' : 'Could not create your account. Please try again.';
      }
    });
  }
}
