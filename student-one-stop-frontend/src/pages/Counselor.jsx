import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { api } from '../api.js'
import DegreePicker from '../components/DegreePicker.jsx'
import PreferencesForm from '../components/PreferencesForm.jsx'

const PLACEHOLDER = {
  Interest: 'Tell me in your own words',
  Skill: 'Tell me in your own words',
  Completed: 'For example: I got 92 percentile in JEE Main. Will I get into a college on my list?',
  Details: 'For example: I enjoy economics and debating, and I am good with numbers and spreadsheets',
  Questions: 'Or type your own answer',
  Feedback: 'What felt wrong, and what would you like instead?',
  'Change Reason': 'What should change in your college list?',
}

export default function Counselor() {
  const [session, setSession] = useState(null)
  const [needsDocuments, setNeedsDocuments] = useState(false)
  const [pending, setPending] = useState('') // the student's words while we wait for the answer
  const [error, setError] = useState('')
  const [text, setText] = useState(useLocation().state?.ask ?? '')
  const end = useRef(null)

  useEffect(() => {
    const open = async () => {
      const onboarding = await api('/onboarding')
      if (!onboarding.complete) return setNeedsDocuments(true)
      try { setSession(await api('/ai/counsellor/session')) }
      catch (e) {
        if (e.status !== 404) throw e
        setSession(await api('/ai/counsellor/session', { method: 'POST' }))
      }
    }
    open().catch((e) => setError(e.message))
  }, [])
  useEffect(() => { end.current?.scrollIntoView({ block: 'nearest' }) }, [session?.messages.length, pending])

  const send = async (path, body, words) => {
    if (pending) return false
    setPending(words); setError('')
    try { setSession(await api(`/ai/counsellor/${path}`, { method: 'POST', body })); return true }
    catch (e) {
      setError(e.message)
      // the answer may have been saved even if the reply never reached us
      try { setSession(await api('/ai/counsellor/session')) } catch { /* keep what is on screen */ }
      return false
    } finally { setPending('') }
  }
  const say = async (message) => { if (message.trim() && await send(session.input === 'ask' ? 'ask' : 'messages', { message }, message)) setText('') }

  if (needsDocuments) return <Navigate to="/documents" replace />
  if (!session) return error ? <div className="notice error" role="alert">{error}</div> : <p role="status">Loading…</p>

  const { input, stage, messages } = session
  const options = messages.at(-1)?.options ?? []
  const asking = input === 'ask'
  const searching = stage === 'Preferences' || stage === 'Change Reason'
  return (
    <div className="counselor">
      <h1>AI Counselor</h1>
      <ol className="chat" aria-live="polite">
        {messages.map((m) => <li key={m.id} className={m.sender === 'Student' ? 'mine' : 'theirs'}><span className="visually-hidden">{m.sender === 'Student' ? 'You' : 'Counselor'}: </span>{m.message}{m.details && <Evidence {...m.details} />}</li>)}
        {pending && <li className="mine">{pending}</li>}
        {pending && <li className="theirs thinking">{asking ? 'Let me check past cutoffs. This can take a minute…' : searching ? 'Checking rankings, fees and student reviews. This can take a few minutes…' : 'Thinking…'}</li>}
      </ol>
      {error && <p className="notice error" role="alert">{error}</p>}

      {!pending && input === 'select_degrees' && <DegreePicker session={session} onSelect={(ids, names) => send('degrees/select', { degree_ids: ids }, `I choose ${names.join(', ')}`)} />}
      {input === 'preferences_form' && <PreferencesForm busy={!!pending} onSubmit={(body) => send('preferences', body, 'Here are my college preferences.')} />}
      {!pending && options.length > 0 && (
        <div className="options">{options.map((o) => <button key={o} className="secondary" onClick={() => say(o)}>{o}</button>)}</div>
      )}
      {(asking || input === 'text' || input === 'options_or_text') && (
        <form className="reply" onSubmit={(e) => { e.preventDefault(); say(text) }}>
          <label className="visually-hidden" htmlFor="reply">Your answer</label>
          <textarea id="reply" rows={['Interest', 'Skill', 'Questions'].includes(stage) ? 1 : 3} maxLength={2000} value={text} placeholder={PLACEHOLDER[stage]} disabled={!!pending}
            onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); say(text) } }} />
          <button disabled={!!pending || !text.trim()}>Send</button>
        </form>
      )}
      {session.next_step === 'college_list' && <Link className="button" to="/list">See my college list</Link>}
      <div ref={end} />
    </div>
  )
}

/** The figures behind an answer about chances, each with the page it came from. */
function Evidence({ chance, cutoffs, next_steps }) {
  return (
    <div className="evidence">
      {chance && <p><strong>Your chances:</strong> <span className="pill">{chance}</span></p>}
      {cutoffs.length > 0 && <><strong>Past cutoffs</strong><ul>{cutoffs.map((c, i) => <li key={i}>{c.college}, {c.exam} {c.year} ({c.category}): {c.cutoff} <a href={c.source_url} target="_blank" rel="noopener noreferrer">Source</a></li>)}</ul></>}
      {next_steps.length > 0 && <><strong>Next steps</strong><ol>{next_steps.map((s, i) => <li key={i}>{s}</li>)}</ol></>}
    </div>
  )
}
