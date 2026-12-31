import { useCallback, useEffect, useState } from 'react'
import { api } from '../api.js'
import Academics from '../components/Academics.jsx'

const STATUSES = ['Pending', 'Under Review', 'Accepted', 'Waitlisted', 'Rejected']
const EVERY = 4000

/** Every application to the signed-in college. Asks the server again every few seconds, so new ones appear by themselves. */
export default function CollegeDashboard({ name, onExpired }) {
  const [list, setList] = useState(null)
  const [error, setError] = useState('')
  const load = useCallback(() => api('/college/applicants').then((rows) => { setList(rows); setError('') }).catch((e) => e.status === 401 ? onExpired() : setError(e.message)), [onExpired])
  useEffect(() => {
    load()
    const timer = setInterval(() => { if (!document.hidden) load() }, EVERY)
    return () => clearInterval(timer)
  }, [load])
  const decide = async (id, status) => {
    try { await api(`/college/applications/${id}/status`, { method: 'PATCH', body: { status } }); await load() }
    catch (e) { setError(e.message) }
  }
  return (
    <>
      <section className="welcome">
        <h1>{name}</h1>
        <p>{list ? `${list.length} ${list.length === 1 ? 'student has' : 'students have'} applied.` : 'Loading applications…'} New applications appear here by themselves.</p>
      </section>
      {error && <p className="notice error" role="alert">{error}</p>}
      {list?.length === 0 && <section className="card"><h2>No applications yet</h2><p>When a student applies, their details show up here within a few seconds.</p></section>}
      <ul className="plain" aria-live="polite">
        {list?.map((a) => (
          <li key={a.id} className="card applicant">
            <div className="row">
              <div><h2>{a.full_name}</h2><p className="muted"><a href={`mailto:${a.email}`}>{a.email}</a></p></div>
              <label>Status<select value={a.status} onChange={(e) => decide(a.id, e.target.value)}>{(STATUSES.includes(a.status) ? STATUSES : [a.status, ...STATUSES]).map((s) => <option key={s}>{s}</option>)}</select></label>
            </div>
            <dl className="summary">
              <div><dt>Course</dt><dd>{a.course_name}</dd></div>
              <div><dt>Class 12</dt><dd>{a.academics?.percentage != null ? `${Number(a.academics.percentage)}%${a.academics.published === false ? ' (predicted)' : ''}` : 'Not given'}</dd></div>
              <div><dt>Entrance exam</dt><dd>{a.academics?.exams.length ? a.academics.exams.join('; ') : 'None'}</dd></div>
              <div><dt>Applied</dt><dd>{new Date(a.submitted_at).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })}</dd></div>
            </dl>
            {a.academics && (
              <details><summary>Full application</summary>
                <p><strong>Interests:</strong> {a.interests}</p>
                {a.statement && <p><strong>Why this course:</strong> {a.statement}</p>}
                {(a.phone || a.city) && <p><strong>Contact:</strong> {[a.phone, a.city].filter(Boolean).join(', ')}</p>}
                <Academics academics={a.academics} />
              </details>
            )}
          </li>
        ))}
      </ul>
    </>
  )
}
