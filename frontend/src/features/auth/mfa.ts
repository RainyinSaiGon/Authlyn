import type { LoginResponse, MfaChallenge } from '@/shared/types/auth';

/** What the sign-in pages hand to `/auth/mfa`, in the router's state because the token must not be in a URL. */
export interface MfaState {
  mfaToken: string;
  /** Where to go after signing in. */
  from?: string;
}

export const MFA_PATH = '/auth/mfa';

/** Whether the user still has to pass the second step (the backend answered 202). */
export function needsSecondStep(result: LoginResponse | MfaChallenge): result is MfaChallenge {
  return 'mfaToken' in result;
}
