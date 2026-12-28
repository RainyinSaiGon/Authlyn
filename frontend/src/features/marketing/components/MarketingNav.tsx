import { Link } from 'react-router-dom';
import { Brand } from '@/components/layout/Brand';
import { SkipLink } from '@/components/layout/SkipLink';
import { Icon } from '@/components/ui/Icon';
import { useSession } from '@/features/auth/session';
import { hasScope } from '@/features/auth/accessToken';

export function MarketingNav({active}: {active: 'product' | 'docs' | 'pricing'}) {
  const session = useSession();
  return <>
    <SkipLink />
    <nav className="public-nav" aria-label="Main">
      <Brand />
      <div className="public-links">
        <Link to="/" aria-current={active === 'product' ? 'page' : undefined}>Product</Link>
        <Link to="/docs" aria-current={active === 'docs' ? 'page' : undefined}>Docs</Link>
        <Link to="/pricing" aria-current={active === 'pricing' ? 'page' : undefined}>Pricing</Link>
        <a href="https://github.com/RainyinSaiGon/Authlyn">GitHub <Icon name="link" size={13} /></a>
      </div>
      <div className="public-actions">
        {session ? <>
          {hasScope(session.accessToken, 'admin') && <Link to="/admin">Admin</Link>}
          <Link className="btn btn-primary" to="/account/profile">Account <Icon name="arrowR" /></Link>
        </> : <>
          <Link to="/auth/sign-in">Sign in</Link>
          <Link className="btn btn-primary" to="/auth/sign-up">Get started <Icon name="arrowR" /></Link>
        </>}
      </div>
    </nav>
  </>;
}
