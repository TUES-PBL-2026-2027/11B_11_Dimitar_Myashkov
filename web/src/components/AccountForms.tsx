import { useState, type FormEvent } from 'react';
import { ApiError, login, register } from '../api/client';
import type { Session } from '../api/types';
import { useT, type Key } from '../i18n';

interface Props {
  /** shown above the form, e.g. why signing in helps */
  note?: string;
  onSignedIn: (session: Session) => void;
}

const USERNAME = /^[A-Za-z0-9_.-]{3,32}$/;

/** Sign in, or switch to sign up; both end with a session. */
export function AccountForms({ note, onSignedIn }: Props) {
  const t = useT();
  const [kind, setKind] = useState<'login' | 'register'>('login');
  const [username, setUsername] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<Key | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, boolean>>({});

  const registering = kind === 'register';

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    if (registering) {
      const local = { username: !USERNAME.test(username), password: password.length < 8 || password.length > 72 };
      setFieldErrors(local);
      if (local.username || local.password) return;
    }
    setBusy(true);
    try {
      const session = registering
        ? await register({ username: username.trim(), email: email.trim(), password })
        : await login({ email: email.trim(), password });
      setPassword('');
      onSignedIn(session);
    } catch (e) {
      setError(errorKey(e, registering));
      if (e instanceof ApiError && e.problem.errors) {
        setFieldErrors(Object.fromEntries(Object.keys(e.problem.errors).map((field) => [field, true])));
      }
    } finally {
      setBusy(false);
    }
  }

  function switchTo(next: 'login' | 'register') {
    setKind(next);
    setError(null);
    setFieldErrors({});
  }

  return (
    <form className="account" onSubmit={submit} noValidate>
      <h2>{t(registering ? 'signUp' : 'signIn')}</h2>
      {note && <p className="hint">{note}</p>}
      {registering && (
        <label className="field">
          {t('username')}
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username"
            maxLength={32} required aria-invalid={fieldErrors.username || undefined} />
          <span className={fieldErrors.username ? 'rule invalid' : 'rule'}>{t('auth.usernameRule')}</span>
        </label>
      )}
      <label className="field">
        {t('email')}
        <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email"
          maxLength={254} required aria-invalid={fieldErrors.email || undefined} />
      </label>
      <label className="field">
        {t('password')}
        <input type="password" value={password} onChange={(e) => setPassword(e.target.value)}
          autoComplete={registering ? 'new-password' : 'current-password'} maxLength={72} required
          aria-invalid={fieldErrors.password || undefined} />
        {registering && (
          <span className={fieldErrors.password ? 'rule invalid' : 'rule'}>{t('auth.passwordRule')}</span>
        )}
      </label>
      {error && <p className="error" role="alert">{t(error)}</p>}
      <button type="submit" className="primary" disabled={busy || !email || !password}>
        {busy ? t('auth.busy') : t(registering ? 'signUp' : 'signIn')}
      </button>
      <p className="hint small switch">
        {t(registering ? 'auth.haveAccount' : 'auth.noAccount')}{' '}
        <button type="button" className="link" onClick={() => switchTo(registering ? 'login' : 'register')}>
          {t(registering ? 'signIn' : 'signUp')}
        </button>
      </p>
    </form>
  );
}

function errorKey(error: unknown, registering: boolean): Key {
  if (!(error instanceof ApiError)) return 'networkError';
  switch (error.problem.status) {
    case 401:
      return 'auth.wrongLogin';
    case 409:
      return 'auth.taken';
    case 400:
      return registering ? 'auth.invalid' : 'auth.wrongLogin';
    default:
      return 'networkError';
  }
}
