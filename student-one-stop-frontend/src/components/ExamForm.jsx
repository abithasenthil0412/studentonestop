import { useEffect, useState } from 'react'
import { api } from '../api.js'

const STATUSES = [['Planned', 'Planning to take it'], ['Awaited', 'Taken, result not out'], ['Declared', 'I have my result']]

/**
 * Entrance exams that fit the student's stream, and the result of each one that is out.
 * part shows only one half, for the first questions: "pick" or "results". Without it both are shown.
 */
export default function ExamForm({ busy, submitLabel, onSubmit, part, onPicked }) {
  const [options, setOptions] = useState(null)
  const [picked, setPicked] = useState({}) // exam name -> { result_status, score, maximum_score, exam_rank }
  const [none, setNone] = useState(false)
  const [all, setAll] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    api('/exams').then((data) => {
      setOptions(data.options)
      setPicked(Object.fromEntries(data.exams.map((e) => [e.exam_name, { ...e, score: e.score ?? '', exam_rank: e.exam_rank ?? '' }])))
    }).catch((e) => setError(e.message))
  }, [])

  if (!options) return error ? <p className="notice error" role="alert">{error}</p> : <p role="status">Loading…</p>
  const toggle = (option) => {
    setNone(false); setError('')
    setPicked(({ [option.exam_name]: had, ...rest }) => had ? rest : { ...rest, [option.exam_name]: { result_status: '', score: '', exam_rank: '', maximum_score: option.maximum_score } })
  }
  const change = (name, values) => { setError(''); setPicked((p) => ({ ...p, [name]: { ...p[name], ...values } })) }
  const submit = (event) => {
    event.preventDefault()
    const exams = Object.entries(picked).map(([exam_name, e]) => ({ ...e, exam_name }))
    if (!exams.length && !none) return setError('Pick an exam, or choose None.')
    if (part === 'pick') return onPicked()
    const open = exams.find((e) => !e.result_status)
    if (open) return setError(`Tell us where you are with ${open.exam_name}.`)
    const empty = exams.find((e) => e.result_status === 'Declared' && !`${e.score}` && !`${e.exam_rank}`)
    if (empty) return setError(`Enter your ${empty.exam_name} result.`)
    onSubmit(exams)
  }
  const shown = options.filter((o) => all || o.relevant || picked[o.exam_name])
  return (
    <form className="exams" onSubmit={submit}>
      <fieldset disabled={busy}>
        {part !== 'results' && <div className="chips" role="group" aria-label="Exams">
          {shown.map((o) => <button type="button" key={o.exam_name} className="secondary" aria-pressed={!!picked[o.exam_name]} title={o.note} onClick={() => toggle(o)}>{o.exam_name}</button>)}
          <button type="button" className="secondary" aria-pressed={none} onClick={() => { setNone(!none); setPicked({}); setError('') }}>None</button>
          {!all && <button type="button" className="link" onClick={() => setAll(true)}>Show other exams</button>}
        </div>}
        {part === 'results' && none && <p>You are not taking any entrance exam. You can add one later on the Documents page.</p>}
        {part !== 'pick' && options.filter((o) => picked[o.exam_name]).map((o) => {
          const e = picked[o.exam_name], out = o.own_maximum ? e.maximum_score : o.maximum_score
          return (
            <div key={o.exam_name} className="exam">
              <h3>{o.exam_name}</h3>
              <p className="muted">{o.note}.</p>
              <div className="chips" role="group" aria-label={`${o.exam_name} result`}>
                {STATUSES.map(([value, label]) => <button type="button" key={value} className="secondary" aria-pressed={e.result_status === value} onClick={() => change(o.exam_name, { result_status: value })}>{label}</button>)}
              </div>
              {e.result_status === 'Declared' && (
                <div className="two">
                  {o.maximum_score != null && <label>{o.exam_name} {o.unit === 'percentile' ? 'percentile' : o.own_maximum ? 'marks' : `marks out of ${o.maximum_score}`}
                    <input type="number" step="any" min="0" max={out} value={e.score} onChange={(x) => change(o.exam_name, { score: x.target.value })} /></label>}
                  {o.own_maximum && <label>Out of<input type="number" min="1" max="5000" required value={e.maximum_score} onChange={(x) => change(o.exam_name, { maximum_score: x.target.value })} /></label>}
                  {o.ranked && <label>{o.exam_name} rank{o.maximum_score != null && ' (if you have it)'}
                    <input type="number" step="1" min="1" max="5000000" value={e.exam_rank} onChange={(x) => change(o.exam_name, { exam_rank: x.target.value })} /></label>}
                </div>
              )}
            </div>
          )
        })}
        {error && <p className="notice error" role="alert">{error}</p>}
        <div className="actions"><button>{busy ? 'Please wait…' : submitLabel}</button></div>
      </fieldset>
    </form>
  )
}
