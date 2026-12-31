import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, supabase } from '../api.js'

// Public on purpose: the demo college is for trying the app. The backend can turn this login off.
const DEMO = { email: 'demo@college.test', password: 'demo1234' }

export default function Auth({ college, onCollege }) {
  const navigate = useNavigate()
  const [who, setWho] = useState(college ? 'college' : '') // '', 'student' or 'college'
  const [creating, setCreating] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const submit = async (event) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const account = { email: form.get('email').trim(), password: form.get('password') }
    setBusy(true); setError('')
    navigate('/', { replace: true }) // every login starts at the dashboard, not at the last page that was open
    let result = creating ? await supabase.auth.signUp(account) : await supabase.auth.signInWithPassword(account)
    // An account made while Supabase still had "Confirm email" on: signing up again activates it now that the setting is off.
    if (result.error?.code === 'email_not_confirmed') result = await supabase.auth.signUp(account)
    setBusy(false)
    if (result.error) setError(result.error.message)
    else if (!result.data.session) {
      console.warn('Supabase returned no session. Turn off "Confirm email" in Authentication > Sign In / Providers > Email.')
      setError('We could not log you in with this account yet. If you already have an account, log in instead. Otherwise, please contact us.')
    }
  }

  const enterCollege = async (account) => {
    setBusy(true); setError('')
    try { onCollege((await api('/demo/college-login', { method: 'POST', body: account })).token); navigate('/', { replace: true }) }
    catch (e) { setError(e.message); setBusy(false) }
  }
  const back = <button type="button" className="link" onClick={() => { setWho(''); setCreating(false); setError(''); navigate('/', { replace: true }) }}>Back</button>

  return (
    <div className="auth">
      <section className="intro">
        <p className="brand">Student One Stop</p>
        <h1>Sit with a counselor. Find the right degree and college for you.</h1>
        <p>Talk through your marks, interests and budget with our AI counselor, and get a college list made for you. Simple and hassle-free.</p>
      </section>
      {!who && (
        <section className="card choose">
          <h2>Welcome. Who is logging in?</h2>
          <button onClick={() => setWho('student')}>Student Login</button>
          <button className="secondary" onClick={() => setWho('college')}>College Login</button>
        </section>
      )}
      {who === 'student' && (
        <form key="student" className="card" onSubmit={submit}>
          <h2>{creating ? 'Create your account' : 'Student Login'}</h2>
          <label>Email<input name="email" type="email" required autoComplete="email" /></label>
          <label>Password<input name="password" type="password" required minLength={6} autoComplete={creating ? 'new-password' : 'current-password'} /></label>
          {error && <p className="notice error" role="alert">{error}</p>}
          <button disabled={busy}>{busy ? 'Please wait…' : creating ? 'Create account' : 'Log in'}</button>
          <button type="button" className="link" onClick={() => { setCreating(!creating); setError('') }}>
            {creating ? 'I already have an account' : 'Create a student account'}
          </button>
          {back}
        </form>
      )}
      {who === 'college' && (
        <form key="college" className="card" onSubmit={(e) => { e.preventDefault(); enterCollege(Object.fromEntries(new FormData(e.currentTarget))) }}>
          <h2>College Login</h2>
          <button type="button" disabled={busy} onClick={() => enterCollege(DEMO)}>{busy ? 'Please wait…' : 'Log in as the demo college'}</button>
          <p className="notice">Or type the demo login yourself:<br />Email <strong>{DEMO.email}</strong><br />Password <strong>{DEMO.password}</strong></p>
          <label>Email<input name="email" type="email" required autoComplete="off" /></label>
          <label>Password<input name="password" type="password" required autoComplete="off" /></label>
          {error && <p className="notice error" role="alert">{error}</p>}
          <button className="secondary" disabled={busy}>Log in</button>
          {back}
        </form>
      )}
    </div>
  )
}
