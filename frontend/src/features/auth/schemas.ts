import { z } from 'zod';

/**
 * Mirrors the backend's `@StrongPassword` (StrongPasswordValidator): 8–128 characters with
 * an uppercase letter, a lowercase letter, a digit and a non-alphanumeric character.
 * Keep the two in sync; the backend stays the authority and rejects anything this misses.
 */
export const PASSWORD_RULES = [
  { id: 'length', label: '8 to 128 characters', test: (v: string) => v.length >= 8 && v.length <= 128 },
  { id: 'upper', label: 'An uppercase letter', test: (v: string) => /[A-Z]/.test(v) },
  { id: 'lower', label: 'A lowercase letter', test: (v: string) => /[a-z]/.test(v) },
  { id: 'digit', label: 'A number', test: (v: string) => /[0-9]/.test(v) },
  { id: 'special', label: 'A symbol (!, #, …)', test: (v: string) => /[^A-Za-z0-9]/.test(v) },
] as const;

export type PasswordRuleId = (typeof PASSWORD_RULES)[number]['id'];

const email = z
  .string()
  .trim()
  .min(1, { error: 'Enter your email address' })
  .pipe(z.email({ error: 'Enter a valid email address' }));

const strongPassword = z
  .string()
  .refine((value) => PASSWORD_RULES.every((rule) => rule.test(value)), {
    error: 'Password does not meet all the requirements',
  });

export const signInSchema = z.object({
  email,
  password: z.string().min(1, { error: 'Enter your password' }),
});

export const signUpSchema = z.object({
  displayName: z.string().trim().max(120, { error: 'Use 120 characters or fewer' }),
  email,
  password: strongPassword,
});

export const forgotPasswordSchema = z.object({ email });

export const resetPasswordSchema = z
  .object({
    newPassword: strongPassword,
    confirmPassword: z.string().min(1, { error: 'Confirm your new password' }),
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    path: ['confirmPassword'],
    error: 'Passwords do not match',
  });

export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, { error: 'Enter your current password' }),
    newPassword: strongPassword,
    confirmPassword: z.string().min(1, { error: 'Confirm your new password' }),
  })
  .refine((values) => values.newPassword !== values.currentPassword, {
    path: ['newPassword'],
    error: 'Choose a password different from the current one',
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    path: ['confirmPassword'],
    error: 'Passwords do not match',
  });

/** Six digits from the app or a recovery code; the backend tells them apart. */
export const mfaCodeSchema = z.object({
  code: z.string().trim().min(1, { error: 'Enter a code' }).max(64, { error: 'That is too long for a code' }),
});

export const mfaPasswordSchema = z.object({
  password: z.string().min(1, { error: 'Enter your password' }),
});

/** What an API key may do (§2.12). */
export const API_KEY_SCOPES = [
  { value: 'orgs:read', label: 'See your organizations, members and roles' },
  { value: 'orgs:write', label: 'Change your organizations, members and roles' },
];

export const apiKeySchema = z.object({
  name: z.string().trim().min(1, { error: 'Enter a name' }).max(120, { error: 'Use at most 120 characters' }),
  scopes: z.array(z.string()).min(1, { error: 'Choose at least one' }),
  /** From a select; empty means never. */
  expiresInDays: z.string(),
});

export type ApiKeyValues = z.infer<typeof apiKeySchema>;
export type MfaCodeValues = z.infer<typeof mfaCodeSchema>;
export type MfaPasswordValues = z.infer<typeof mfaPasswordSchema>;
export type SignInValues = z.infer<typeof signInSchema>;
export type SignUpValues = z.infer<typeof signUpSchema>;
export type ForgotPasswordValues = z.infer<typeof forgotPasswordSchema>;
export type ChangePasswordValues = z.infer<typeof changePasswordSchema>;
export type ResetPasswordValues = z.infer<typeof resetPasswordSchema>;
