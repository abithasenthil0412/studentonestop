import { useState } from 'react'

const row = (subject = '') => ({ subject, score: '', maximum_score: 100 })

/** Marks typed in by hand. Predicted marks can also be one overall percentage. */
export default function MarksForm({ type, predicted, busy, onSubmit }) {
  const [rows, setRows] = useState(() => predicted ? [row()] : [row(), row(), row(), row(), row()])
  const [overall, setOverall] = useState('')
  const change = (i, values) => setRows((all) => all.map((r, n) => n === i ? { ...r, ...values } : r))
  const submit = (event) => {
    event.preventDefault()
    onSubmit({ document_type: type, subjects: rows.filter((r) => r.subject.trim() || r.score !== ''), overall_percentage: overall || null })
  }
  const nothing = !overall && rows.every((r) => !r.subject.trim() && r.score === '')
  return (
    <form onSubmit={submit}>
      <fieldset disabled={busy}>
        {predicted && <label>Overall percentage<input type="number" step="any" min="0" max="100" value={overall} onChange={(e) => setOverall(e.target.value)} /></label>}
        {predicted && <p className="muted">Or enter your predicted marks in at least 3 subjects.</p>}
        <div className="marks-form">
          <span aria-hidden="true">Subject</span><span aria-hidden="true">Marks</span><span aria-hidden="true">Out of</span>
          {rows.map((r, i) => [
            <input key={`s${i}`} aria-label={`Subject ${i + 1}`} maxLength={100} value={r.subject} onChange={(e) => change(i, { subject: e.target.value })} />,
            <input key={`m${i}`} aria-label={`Marks ${i + 1}`} type="number" step="any" min="0" max={r.maximum_score} value={r.score} onChange={(e) => change(i, { score: e.target.value })} />,
            <input key={`o${i}`} aria-label={`Out of ${i + 1}`} type="number" min="1" max="1000" value={r.maximum_score} onChange={(e) => change(i, { maximum_score: e.target.value })} />,
          ])}
        </div>
        <div className="row"><button type="button" className="link" disabled={rows.length >= 15} onClick={() => setRows((all) => [...all, row()])}>Add a subject</button>
          <button disabled={nothing}>{busy ? 'Saving…' : 'Save these marks'}</button></div>
      </fieldset>
    </form>
  )
}
