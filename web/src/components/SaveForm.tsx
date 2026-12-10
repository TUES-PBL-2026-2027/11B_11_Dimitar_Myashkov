import { useState, type FormEvent } from 'react';
import { useT } from '../i18n';

interface Props {
  defaultName: string;
  signedIn: boolean;
  /** saves under the given name; rejects when it failed */
  onSave: (name: string) => Promise<void>;
  /** asks the user to sign in first */
  onSignIn: () => void;
}

/**
 * Saves the shown route or ride. Give it a new `key` for every new route, so the name and the "saved"
 * note start fresh.
 */
export function SaveForm({ defaultName, signedIn, onSave, onSignIn }: Props) {
  const t = useT();
  const [name, setName] = useState(defaultName);
  const [status, setStatus] = useState<'idle' | 'saving' | 'saved' | 'error'>('idle');

  if (!signedIn) {
    return (
      <button type="button" className="secondary save-signin" onClick={onSignIn}>
        ☆ {t('signInToSave')}
      </button>
    );
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    setStatus('saving');
    try {
      await onSave(name);
      setStatus('saved');
    } catch {
      setStatus('error');
    }
  }

  return (
    <form className="save" onSubmit={submit}>
      <label className="field">
        {t('routeName')}
        <span className="save-row">
          <input value={name} maxLength={100} required disabled={status === 'saved'}
            onChange={(e) => setName(e.target.value)} />
          <button type="submit" className="primary" disabled={!name.trim() || status === 'saving' || status === 'saved'}>
            {status === 'saving' ? t('saving') : `☆ ${t('save')}`}
          </button>
        </span>
      </label>
      {status === 'saved' && <p className="ok" role="status">✓ {t('savedOk')}</p>}
      {status === 'error' && <p className="error" role="alert">{t('saveFailed')}</p>}
    </form>
  );
}
