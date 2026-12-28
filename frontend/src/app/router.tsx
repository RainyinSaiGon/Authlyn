import { lazy, Suspense } from 'react';
import { createBrowserRouter, type RouteObject } from 'react-router-dom';

import { SignIn }          from '@/features/auth/screens/SignIn';
import { SignUp }          from '@/features/auth/screens/SignUp';
import { ForgotPassword }  from '@/features/auth/screens/ForgotPassword';
import { ResetPassword }   from '@/features/auth/screens/ResetPassword';
import { VerifyEmail }     from '@/features/auth/screens/VerifyEmail';
import { MFAChallenge }    from '@/features/auth/screens/MFAChallenge';
import { PasskeyEnroll }   from '@/features/auth/screens/PasskeyEnroll';
import { SSORedirect }     from '@/features/auth/screens/SSORedirect';
import { OAuthCallback }   from '@/features/auth/screens/OAuthCallback';

import { Consent }         from '@/features/auth/screens/Consent';
import { OAuthError }      from '@/features/auth/screens/OAuthError';
import { SignedOut }       from '@/features/auth/screens/SignedOut';

import { Landing }  from '@/features/marketing/screens/Landing';
import { Pricing }  from '@/features/marketing/screens/Pricing';
import { Docs }     from '@/features/marketing/screens/Docs';

import { NotFound }    from '@/features/errors/screens/NotFound';
import { ServerError } from '@/features/errors/screens/ServerError';
import { Maintenance } from '@/features/errors/screens/Maintenance';

import { RequireAuth }  from '@/components/auth/RequireAuth';
import { RequireAdmin } from '@/components/auth/RequireAdmin';

// Load each console once, after the corresponding access check.
const loading = <p className="p-6 text-fg-2" role="status">Loading…</p>;

function accountScreen(name: keyof typeof import('./accountScreens')) {
  const Screen = lazy(async () => ({ default: (await import('./accountScreens'))[name] }));
  return <RequireAuth><Suspense fallback={loading}><Screen /></Suspense></RequireAuth>;
}

function adminScreen(name: keyof typeof import('./adminScreens')) {
  const Screen = lazy(async () => ({ default: (await import('./adminScreens'))[name] }));
  return <RequireAdmin><Suspense fallback={loading}><Screen /></Suspense></RequireAdmin>;
}

function previewScreen(name: keyof typeof import('./previewScreens')) {
  const Screen = lazy(async () => ({ default: (await import('./previewScreens'))[name] }));
  return <Suspense fallback={loading}><Screen /></Suspense>;
}

/** Every route in the app. Exported so tests can mount any page in a memory router. */
export const routes: RouteObject[] = [
  // Marketing
  { path: '/',        element: <Landing /> },
  { path: '/pricing', element: <Pricing /> },
  { path: '/docs',    element: <Docs /> },

  // Auth flows
  { path: '/auth/sign-in',         element: <SignIn /> },
  { path: '/auth/sign-up',         element: <SignUp /> },
  { path: '/auth/forgot-password', element: <ForgotPassword /> },
  { path: '/auth/reset-password',  element: <ResetPassword /> },
  { path: '/auth/verify-email',    element: <VerifyEmail /> },
  { path: '/auth/mfa',             element: <MFAChallenge /> },
  { path: '/auth/passkey-enroll',  element: <PasskeyEnroll /> },
  { path: '/auth/sso',             element: <SSORedirect /> },
  { path: '/oauth/callback',       element: <OAuthCallback /> },
  { path: '/oauth/consent',        element: <Consent /> },
  { path: '/oauth/error',          element: <OAuthError /> },
  { path: '/oauth/signed-out',     element: <SignedOut /> },

  // Account (gated)
  { path: '/account/profile',  element: accountScreen('Profile') },
  { path: '/account/security', element: accountScreen('Security') },
  { path: '/account/sessions', element: accountScreen('Sessions') },
  { path: '/account/apps',     element: accountScreen('ConnectedApps') },
  { path: '/account/keys',     element: accountScreen('ApiKeys') },

  // Admin console (gated — requires admin role in JWT)
  { path: '/admin',           element: adminScreen('Overview') },
  { path: '/admin/users',     element: adminScreen('Users') },
  { path: '/admin/users/:id', element: adminScreen('UserDetail') },
  { path: '/admin/roles',     element: adminScreen('Roles') },
  { path: '/admin/orgs',      element: adminScreen('Organizations') },
  { path: '/admin/apps',      element: adminScreen('Applications') },
  // Not /admin/apps/new, because "new" is a valid client ID.
  { path: '/admin/new-app',   element: adminScreen('NewApplication') },
  { path: '/admin/apps/:clientId', element: adminScreen('ApplicationDetail') },
  { path: '/admin/sessions',  element: adminScreen('AdminSessions') },
  { path: '/admin/audit',     element: adminScreen('AuditLog') },
  { path: '/admin/settings',  element: adminScreen('Settings') },

  // Developer tools (gated)
  { path: '/admin/keys',     element: adminScreen('DevApiKeys') },
  { path: '/admin/webhooks', element: adminScreen('Webhooks') },
  { path: '/admin/jwks',     element: adminScreen('JWKS') },

  // Onboarding
  { path: '/onboarding', element: previewScreen('Onboarding') },

  // Mobile previews
  { path: '/mobile/sign-in', element: previewScreen('MobileSignIn') },
  { path: '/mobile/mfa',     element: previewScreen('MobileMFA') },
  { path: '/mobile/passkey', element: previewScreen('MobilePasskey') },

  // Error pages
  { path: '/500',         element: <ServerError /> },
  { path: '/maintenance', element: <Maintenance /> },

  // 404
  { path: '*', element: <NotFound /> },
];

export const router = createBrowserRouter(routes);
