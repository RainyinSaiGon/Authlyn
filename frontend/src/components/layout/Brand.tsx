import { Link } from 'react-router-dom';

export function Brand() {
  return <Link className="wordmark" to="/">
    <img width="32" height="35" alt="" src="/favicon.svg" />Authlyn
  </Link>;
}
