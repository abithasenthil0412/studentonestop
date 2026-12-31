import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'

export default function DegreePicker({ session, onSelect }) {
  const needed = session.degrees_to_select
  const [chosen, setChosen] = useState([])
  const [open, setOpen] = useState(null)
  const latest = session.degrees.filter((d) => d.is_latest), earlier = session.degrees.filter((d) => !d.is_latest)
  const toggle = (id) => setChosen((ids) => ids.includes(id) ? ids.filter((x) => x !== id) : ids.length < needed ? [...ids, id] : ids)
  const names = chosen.map((id) => session.degrees.find((d) => d.id === id)?.degree_name)
  const cards = (degrees) => (
    <ul className="degrees">
      {degrees.map((d) => (
        <li key={d.id}><button className={`degree ${chosen.includes(d.id) ? 'chosen' : ''}`} onClick={() => setOpen(d)}>{d.degree_name}{chosen.includes(d.id) && <span className="tick"> ✓<span className="visually-hidden"> selected</span></span>}</button></li>
      ))}
    </ul>
  )
  return (
    <section aria-label="Suggested degrees">
      {cards(latest)}
      {earlier.length > 0 && <details open={session.regenerations_left === 0}><summary>Degrees from earlier lists</summary>{cards(earlier)}</details>}
      <div className="row bar">
        <span>{chosen.length} of {needed} selected</span>
        <button disabled={chosen.length !== needed} onClick={() => onSelect(chosen, names)}>Continue with these {needed}</button>
      </div>
      {open && <DegreeDialog degree={open} chosen={chosen.includes(open.id)} full={chosen.length >= needed} onToggle={() => { toggle(open.id); setOpen(null) }} onClose={() => setOpen(null)} />}
    </section>
  )
}

function DegreeDialog({ degree, chosen, full, onToggle, onClose }) {
  const ref = useRef(null)
  const [detail, setDetail] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { if (!ref.current.open) ref.current.showModal() }, [])
  useEffect(() => { api(`/ai/counsellor/degrees/${degree.id}`).then(setDetail).catch((e) => setError(e.message)) }, [degree.id])
  return (
    <dialog ref={ref} aria-labelledby="degree-title" onClose={onClose}>
      <h2 id="degree-title">{degree.degree_name}</h2>
      {error && <p className="notice error" role="alert">{error}</p>}
      {!detail && !error && <p role="status">Loading…</p>}
      {detail && (
        <>
          <h3>What it is about</h3><p>{detail.about}</p>
          <h3>Why it suits you</h3><p>{detail.suitability}</p>
          <details className="records"><summary>Your records behind this</summary>
            <ul>
              {detail.based_on.marks.map((m, i) => <li key={i}>{m.subject} ({m.exam_type}): {Number(m.score)} / {Number(m.maximum_score)}</li>)}
              {detail.based_on.achievements.map((a, i) => <li key={`a${i}`}>{[a.title, a.result].filter(Boolean).join(': ')}</li>)}
            </ul>
          </details>
          <h3>Future relevance</h3><p>{detail.future_relevance}</p>
          <h3>Job market</h3><p>{detail.job_market}</p>
        </>
      )}
      <div className="row">
        <button className="secondary" onClick={() => ref.current.close()}>Close</button>
        <button disabled={!chosen && full} onClick={onToggle}>{chosen ? 'Remove from my 3' : full ? 'You already have 3' : 'Select this degree'}</button>
      </div>
    </dialog>
  )
}
