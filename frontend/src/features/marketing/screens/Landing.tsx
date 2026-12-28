import { Link } from 'react-router-dom';
import { Icon } from '@/components/ui/Icon';
import { Brand } from '@/components/layout/Brand';
import { useSession } from '@/features/auth/session';
import { IdentityPrint } from '../components/IdentityPrint';
import { MarketingNav } from '../components/MarketingNav';

const FEATURES = [
  { title: 'Two-step sign-in', icon: 'shield', to: '/account/security', desc: 'Add an authenticator app and save recovery codes for when your phone is out of reach.' },
  { title: 'Connected apps', icon: 'app', to: '/account/apps', desc: 'Review the permissions you’ve granted and remove access when you stop using an app.' },
  { title: 'Active sessions', icon: 'device', to: '/account/sessions', desc: 'Check which browsers are signed in and sign out a device you no longer use.' },
] as const;

export function Landing() {
  const session = useSession();
  return (
    <div className="public-site">
      <MarketingNav active="product" />
      <main id="main-content" className="public-wrap">
        <section className="identity-hero">
          <div>
            <p className="eyeline">Open-source identity infrastructure</p>
            <h1>One identity.<br /><span>Many apps.</span></h1>
            <p className="intro">Sign in across apps with OpenID Connect. Manage your devices, permissions and API keys in one place.</p>
            <div className="hero-actions">
              <Link className="btn btn-primary" to={session ? '/account/security' : '/auth/sign-up'}>
                {session ? 'Review security' : 'Create account'} <Icon name="arrowR" />
              </Link>
              <Link className="btn btn-ghost" to="/docs"><Icon name="code" /> Quickstart</Link>
            </div>
          </div>
          <IdentityPrint />
        </section>
        <div className="capabilities">
          {FEATURES.map(f => <Link to={f.to} key={f.to}>
            <Icon name={f.icon} size={23} />
            <h2>{f.title} <Icon name="arrowR" /></h2><p>{f.desc}</p>
          </Link>)}
        </div>
      </main>
      <footer className="public-wrap"><Brand /><a href="https://github.com/RainyinSaiGon/Authlyn/blob/main/SECURITY.md">Report a security issue</a></footer>
    </div>
  );
}
