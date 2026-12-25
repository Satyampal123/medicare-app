import { AbstractControl, Validators } from '@angular/forms';

export const emailRules = [
  Validators.required, Validators.email, Validators.maxLength(254), Validators.pattern(/.+@.+\..+/)
];

export function passwordLimit(control: AbstractControl) {
  return new TextEncoder().encode(control.value).length > 72 ? { tooLong: true } : null;
}

export const nonBlank = Validators.pattern(/\S/);
