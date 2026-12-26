# [Use Case] Verify Email Address

## Actors

- Primary: End User
- Secondary: Email Service

## Trigger

- User clicks the verification link delivered to their email after sign-up or an email-change request.

## Preconditions

- User account exists.
- A valid, unexpired email-verification token is stored for the account.

## Main Flow

1. The page at `/auth/verify-email` reads the token from the URL and removes it from the address bar.
2. If the user is not signed in, the page asks them to sign in first and then continues.
3. System checks that the token exists, has not expired, and was sent to the signed-in user.
4. System marks the user's email as verified (`email_verified = true`).
5. System deletes the user's verification tokens.
6. The page says the email is confirmed and links to the account.

## Alternative Flows

- **Token expired or invalid, or sent to another account:** the page says the link isn't valid and offers to send a new one.
- **Email already verified:** treated as success.

## Postconditions

- `email_verified = true` on the user record.
- Verification tokens deleted.
- Audit log entry written (`user.email_verified`).

## Related APIs/Tasks

- APIs: `POST /api/auth/verify-email`, `POST /api/auth/verify-email/resend`
- Tasks: [01-03](../tasks/01-03-signup-endpoint.md), [06-02](../tasks/06-02-contact-change-export-deletion-and-custom-claims.md)
