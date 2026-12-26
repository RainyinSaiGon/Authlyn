# [Use Case] Complete MFA Challenge

## Actors

- Primary: End User

## Trigger

- System presents the MFA challenge screen during sign-in after the password step succeeds.

## Preconditions

- User passed the password verification step.
- User has an active MFA factor enrolled.

## Main Flow

1. System redirects the user to `/auth/mfa` and presents the MFA challenge screen.
2. User opens their authenticator app and reads the current 6-digit code.
3. User enters the code into the code field.
4. System validates the code against the stored TOTP secret (allows ±1 time-step drift).
5. System marks the MFA step as satisfied.
6. System creates a session record and issues access and refresh tokens.
7. User is redirected to the post-login destination.

## Alternative Flows

- **Invalid code:** system rejects it (`403`); user may retry.
- **Too many failed attempts:** after 10 attempts in 15 minutes the system answers `429` until the window ends.
- **More than 5 minutes since the password step:** system answers `401` and the user signs in again.
- **User selects "Use a backup code":** flow continues at UC-12.

## Postconditions

- MFA step satisfied.
- Session and tokens issued.
- The session records that two steps were passed.

## Related APIs/Tasks

- APIs: `POST /api/public/auth/mfa/challenge`
- Tasks: [03-01](../tasks/03-01-totp-mfa-and-recovery-codes.md)
