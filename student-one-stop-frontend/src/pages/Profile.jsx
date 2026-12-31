import { useState } from 'react'
import { api } from '../api.js'

/** Shown once, right after the first login. */
export default function Profile({ user, onSaved }) {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const submit = async (event) => {
    event.preventDefault()
    const full_name = new FormData(event.currentTarget).get('full_name').trim()
    if (!full_name) return setError('Enter your name to continue.')
    setBusy(true); setError('')
    try { await api('/students/profile', { method: 'POST', body: { full_name, email: user.email } }); onSaved() }
    catch (e) { setError(e.message); setBusy(false) }
  }
  return (
    <form className="card narrow" onSubmit={submit}>
      <h1>What is your name?</h1>
      <label>Your name<input name="full_name" required maxLength={100} autoComplete="name" autoFocus defaultValue={user.user_metadata?.full_name ?? ''} /></label>
      {error && <p className="notice error" role="alert">{error}</p>}
      <button disabled={busy}>{busy ? 'Saving…' : 'Continue'}</button>
    </form>
  )
}
