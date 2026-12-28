import { Link } from 'react-router-dom';
import { MarketingNav } from '../components/MarketingNav';

const source = 'https://github.com/RainyinSaiGon/Authlyn';
const topics = [
  ['Get started', source+'#run-it-locally'],
  ['Auth', source+'/blob/main/docs/architecture/auth.md'],
  ['Orgs & RBAC', source+'/blob/main/docs/architecture/api-endpoints.md#4-organization-endpoints'],
  ['API reference', source+'/blob/main/docs/architecture/api-endpoints.md'],
];

export function Docs() {
  return <div className="public-site">
    <MarketingNav active="docs" />
    <main className="public-wrap guide" id="main-content">
      <aside>
        <p className="eyeline">On GitHub</p>
        {topics.map(([label,url]) => <a key={label} href={url}>{label}</a>)}
      </aside>
      <article>
        <p className="eyeline">OpenID Connect</p>
        <h1>Quickstart</h1>
        <p>Connect a web app to a local Authlyn instance using the authorization code flow with PKCE.</p>
        <h2>1. Run Authlyn locally</h2>
        <p>Follow the <a href={topics[0]![1]}>setup guide</a> to start the API and web console. Open the discovery document to check your issuer and endpoints.</p>
        <pre className="codeblock">http://localhost:8080/.well-known/openid-configuration</pre>
        <h2>2. Register an application</h2>
        <p>As an administrator, open <Link to="/admin/apps">Applications</Link>. Register your client with its exact callback URL. Select only the permissions your app needs, including <code>openid</code> for sign-in.</p>
        <h2>3. Connect your client</h2>
        <p>Configure your OpenID Connect library with the issuer, client ID and callback URL. Use PKCE with S256. Sign in and check the permissions before granting access.</p>
        <p className="guide-tip">Keep client secrets on the server. A browser app needs a public client without a secret.</p>
        <a href={source+'/blob/main/docs/architecture/oidc-authorization-server.md'}>Read the authorization server guide →</a>
      </article>
    </main>
  </div>;
}
