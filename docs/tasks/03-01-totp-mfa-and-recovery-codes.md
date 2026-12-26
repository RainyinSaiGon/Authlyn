# [Task] TOTP MFA and Recovery Codes

> **Implementation Rules**
> 1. Keep MFA enrollment and MFA challenge logic separate.
> 2. Recovery codes must be stored and compared securely.
> 3. Update lifecycle docs for MFA enrollment states.

## GitHub Issue
- Link: TBD

---

## Overview

Implement TOTP-based MFA enrollment, verification, and recovery code support.

---

## Scope

### Backend

- [x] Add MFA factor persistence
- [x] Add TOTP enrollment and verification endpoints
- [x] Add recovery code generation and consumption
- [ ] Let a platform admin turn it off for a user who lost phone and recovery codes

### Frontend

- [x] Set-up on the account Security page and the code page during sign-in

### Tests

- [x] TOTP enrollment tests
- [x] TOTP verification tests
- [x] Recovery code tests

---

## Completion Criteria

- [x] Users can enroll in TOTP MFA
- [x] Users can complete MFA challenges
- [x] Recovery codes work safely

---

## Related Use Cases

- [UC-10](../UC/UC-10-enroll-totp.md) — user enrolls a TOTP authenticator app as an MFA factor
- [UC-11](../UC/UC-11-mfa-challenge.md) — user completes an MFA challenge during sign-in
- [UC-12](../UC/UC-12-use-recovery-code.md) — user signs in using a backup recovery code
- [UC-13](../UC/UC-13-remove-mfa.md) — user removes a registered MFA factor from their account

## Related Tasks

- Prerequisite: [01-05](./01-05-refresh-logout-and-password-reset.md)
- Follow-up: [03-02](./03-02-oauth-authorization-server.md), [08-01](./08-01-webauthn-and-passkeys.md)
