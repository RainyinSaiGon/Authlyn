import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '@/components/ui/Icon';
import { Segmented } from '@/components/ui/Segmented';
import { MarketingNav } from '../components/MarketingNav';

type TierVariant = 'ghost' | 'primary';

interface Tier {
  name: string;
  price: string;
  unit?: string;
  blurb: string;
  features: string[];
  variant: TierVariant;
  accent: boolean;
}

const TIERS: Tier[] = [
  {
    name: 'Build', price: 'Free', blurb: 'For prototypes and weekend projects.',
    features: ['5,000 MAU', 'Email and password', '1 organization', 'Authenticator app'],
    variant: 'ghost', accent: false,
  },
  {
    name: 'Team', price: '$0.012', unit: '/ MAU · month', blurb: 'For teams running several apps.',
    features: ['Unlimited MAU', 'OpenID Connect', 'Organizations & RBAC', 'Audit log', 'Webhooks'],
    variant: 'primary', accent: true,
  },
  {
    name: 'Scale', price: 'Custom', blurb: 'For custom infrastructure needs.',
    features: ['Everything in Team', 'Dedicated infrastructure', 'Custom capacity planning'],
    variant: 'ghost', accent: false,
  },
];

export function Pricing() {
  const [billing, setBilling] = useState('Monthly');

  return (
    <div className="public-site">
      <MarketingNav active="pricing" />

      <main id="main-content" className="public-wrap pricing">
        <section className="text-center">
          <p className="eye">PRICING</p>
          <h1>Plan preview</h1>
          <p className="lead">Illustrative plans per monthly active user (MAU). Authlyn is currently self-hosted. No subscriptions are sold here.</p>
          <div className="flex justify-center mt-7">
            <Segmented
              label="Billing period"
              options={['Monthly', 'Yearly · save 18%']}
              value={billing}
              onChange={setBilling}
            />
          </div>
        </section>

        {/* Tier cards */}
        <section className="pt-10 pb-16 grid md:grid-cols-3 gap-4">
          {TIERS.map((tier) => (
            <article key={tier.name} className={`glass${tier.accent ? ' accent' : ''} p-7 flex flex-col gap-[18px]`}>
              <div>
                <p className="eye">{tier.name}</p>
                <div className="flex flex-wrap items-baseline gap-2 mt-[14px]">
                  <span className="text-[32px] font-medium tracking-[-0.02em] leading-none">{billing !== 'Monthly' && tier.unit ? '$0.00984' : tier.price}</span>
                  {tier.unit && (
                    <span className="text-fg-3 text-[13px] font-mono">{tier.unit}</span>
                  )}
                </div>
                <p className="text-fg-2 text-[13.5px] mt-[10px] m-0">{tier.blurb}</p>
              </div>
              <Link to="/docs" className={`btn btn-${tier.variant} justify-center`}>Self-host Authlyn</Link>
              <div className="border-t border-border pt-4 flex flex-col gap-[10px]">
                {tier.features.map((f) => (
                  <div key={f} className="flex items-center gap-[10px] text-[13px] text-fg-2">
                    <Icon name="check" size={14} className="text-mint shrink-0" />
                    <span>{f}</span>
                  </div>
                ))}
              </div>
            </article>
          ))}
        </section>
      </main>
    </div>
  );
}
