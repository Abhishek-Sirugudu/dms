export type DemoAccount = {
  username: string;
  password: string;
  role: 'OWNER' | 'SALE_STAFF' | 'ACCOUNTANT';
  badge: string;
};

const DEMO_PASSWORD = (import.meta.env.VITE_DEMO_PASSWORD ?? '').trim();

export const HAS_DEMO_SHORTCUTS =
  import.meta.env.VITE_DEMO_MODE === 'true' && DEMO_PASSWORD.length > 0;

export const DEMO_ACCOUNTS: readonly DemoAccount[] = HAS_DEMO_SHORTCUTS
  ? [
      { username: 'owner', password: DEMO_PASSWORD, role: 'OWNER', badge: 'O' },
      { username: 'sale', password: DEMO_PASSWORD, role: 'SALE_STAFF', badge: 'S' },
      { username: 'accountant', password: DEMO_PASSWORD, role: 'ACCOUNTANT', badge: 'A' },
    ]
  : [];

export const DEFAULT_DEMO_ACCOUNT: DemoAccount | undefined = DEMO_ACCOUNTS[0];
