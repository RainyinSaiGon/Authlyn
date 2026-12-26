import { Link } from 'react-router-dom';
import { Avatar } from '@/components/ui/Avatar';
import { userLabel } from '@/shared/format';

/** Whose row it is, with a link to that user. */
export function UserCell({ user }: { user: { userId: string; email: string; displayName: string | null } }) {
  return (
    <div className="flex items-center gap-3">
      <Avatar name={userLabel(user)} />
      <div>
        <Link to={`/admin/users/${user.userId}`} className="font-medium text-inherit">{userLabel(user)}</Link>
        {user.displayName && <div className="text-fg-3 text-[12px] font-mono mt-[2px]">{user.email}</div>}
      </div>
    </div>
  );
}
