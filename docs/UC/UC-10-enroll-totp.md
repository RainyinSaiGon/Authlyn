# [Use Case] Enroll TOTP MFA

## Actors

- Primary: End User

## Trigger

- User clicks "Set up" on the Two-step authentication card in Account > Security.

## Preconditions

- User is authenticated.
- No active TOTP factor exists on the account.

## Main Flow

1. User enters their password, if the account has one.
2. System generates a TOTP secret (RFC 6238) and encodes a QR code in the response.
3. System presents the QR code and the raw secret (for manual entry).
4. User scans the QR code with an authenticator app (e.g. Google Authenticator, Authy).
5. User enters the 6-digit code shown in the app to confirm the secret is correct.
6. System verifies the code against the secret (allows ±1 time-step drift).
7. System stores the TOTP secret encrypted at rest and marks the factor as active.
8. System generates 8 one-time recovery codes and presents them once.
9. User saves the recovery codes.

## Alternative Flows

- **Invalid TOTP code during confirmation:** system rejects and asks the user to try again.
- **User leaves without saving the codes:** new ones can be made later with a code from the app.

## Postconditions

- TOTP factor active on the account.
- Recovery codes stored (hashed, one-time use).
- Audit log entry written (`mfa.totp_enrolled`).

## Related APIs/Tasks

- APIs: `POST /api/auth/mfa/totp/enroll`, `POST /api/auth/mfa/totp/confirm`
- Tasks: [03-01](../tasks/03-01-totp-mfa-and-recovery-codes.md)
