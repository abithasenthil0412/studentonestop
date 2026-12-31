import { useState } from 'react'
import { api } from '../api.js'
import ExamForm from './ExamForm.jsx'
import MarksForm from './MarksForm.jsx'
import MarksTable from './MarksTable.jsx'
import Picker from './Picker.jsx'

export const TENTH = '10th Marksheet', TWELFTH = '12th Marksheet', PREDICTED = 'Predicted 12th Marks'
const NUMBER = { tenth: 1, published: 2, twelfth: 2, predicted: 2, stream: 3, exams: 4, results: 5 }
const STREAM_HINT = { PCM: 'Physics, Chemistry, Maths', PCB: 'Physics, Chemistry, Biology', PCMB: 'Physics, Chemistry, Maths, Biology', Commerce: 'Accountancy, Business Studies', 'Arts / Humanities': 'History, Political Science and similar' }

/** The first questions, one at a time and in order. The backend decides which step comes next. */
export default function Onboarding({ data, setData, start, upload, busy, setBusy, errors, setErrors, onDone, children }) {
  const [step, setStep] = useState(start ?? data.next_step)
  const [chosen, setStream] = useState('')
  const stream = chosen || data.stream || data.suggested_stream || '' // the 12th marksheet suggests one
  const [extras, setExtras] = useState(data.extra_subjects ?? [])

  const order = ['tenth', 'published', data.twelfth_published ? 'twelfth' : 'predicted', 'stream', 'exams', 'results']
  const follow = (from, latest) => { // the step after this one, or the first one that is still open
    const path = ['tenth', 'published', latest.twelfth_published ? 'twelfth' : 'predicted', 'stream', 'exams']
    const open = path.indexOf(latest.next_step), next = path.indexOf(from) + 1
    setErrors({})
    setStep(path[open === -1 ? next : Math.min(open, next)])
    window.scrollTo(0, 0)
  }
  const put = async (path, body, from) => {
    setBusy(from); setErrors({})
    try { const latest = await api(path, { method: 'PUT', body }); if (path !== '/exams') setData(latest); return latest }
    catch (e) { setErrors({ [from]: e.message }); return null }
    finally { setBusy('') }
  }
  const save = async (path, body, from) => { const latest = await put(path, body, from); if (latest) follow(from, latest) }
  const saveExams = async (exams) => { if (await put('/exams', { exams }, 'exams')) onDone() }
  const error = errors[step] && <p className="notice error" role="alert">{errors[step]}</p>
  const marks = (type, exam, from) => {
    const have = data.academic_records.some((r) => r.exam_type === exam)
    return (
      <>
        {have && <><p>Check that these are right.</p><MarksTable data={data} exam={exam} /><div className="actions"><button disabled={!!busy} onClick={() => follow(from, data)}>Continue</button></div></>}
        <div className={have ? 'exam' : ''}>
          {have && <h3>Something wrong?</h3>}
          <Picker type={type} label={have ? 'Upload another PDF' : 'Upload marksheet (PDF)'} accept=".pdf" secondary={have} busy={busy} error={errors[type]} upload={upload} />
          <details className="by-hand"><summary>Or type the marks in</summary>
            <MarksForm key={have} type={type} busy={!!busy} onSubmit={(body) => put('/onboarding/marks', body, from)} />
          </details>
          {error}
        </div>
      </>
    )
  }
  const at = order.indexOf(step)
  return (
    <>
      <h1>Let's get to know you</h1>
      <div className="stepper"><span>Step {NUMBER[step]} of 5</span><progress value={NUMBER[step]} max={5} aria-hidden="true" /></div>
      <section className="card">
        {step === 'tenth' && <><h2>Your 10th marks</h2>{marks(TENTH, '10th Board', 'tenth')}</>}
        {step === 'published' && (
          <>
            <h2>Have your 12th marks been published?</h2>
            <div className="buttons">
              <button disabled={!!busy} onClick={() => save('/onboarding/published', { published: true }, 'published')}>Yes</button>
              <button className="secondary" disabled={!!busy} onClick={() => save('/onboarding/published', { published: false }, 'published')}>No, not yet</button>
            </div>
            {error}
          </>
        )}
        {step === 'twelfth' && <><h2>Your 12th marks</h2>{marks(TWELFTH, '12th Board', 'twelfth')}</>}
        {step === 'predicted' && (
          <>
            <h2>Do you have predicted 12th marks? <span className="muted">optional</span></h2>
            <p className="muted">These are only a guide. Add your real marks on the Documents page when they are published.</p>
            <MarksTable data={data} exam="12th Predicted" />
            <MarksForm type={PREDICTED} predicted busy={!!busy} onSubmit={(body) => save('/onboarding/marks', body, 'predicted')} />
            {error}
            <button className="link" disabled={!!busy} onClick={() => data.academic_records.some((r) => r.exam_type === '12th Predicted') ? follow('predicted', data) : save('/onboarding/marks', { document_type: PREDICTED, subjects: [] }, 'predicted')}>
              {data.academic_records.some((r) => r.exam_type === '12th Predicted') ? 'Keep these and continue' : 'Skip this'}</button>
          </>
        )}
        {step === 'stream' && (
          <>
            <h2>Which stream did you pick in 12th?</h2>
            <div className="options" role="group" aria-label="Stream">
              {data.stream_options.map((s) => <button key={s} className="secondary" aria-pressed={stream === s} onClick={() => setStream(s)}><strong>{s}</strong> <span className="hint">{STREAM_HINT[s]}</span></button>)}
            </div>
            <h3>Any of these subjects too? <span className="muted">optional</span></h3>
            <div className="chips" role="group" aria-label="Other subjects">
              {data.extra_subject_options.filter((s) => s !== 'Mathematics' || !['PCM', 'PCMB'].includes(stream)).map((s) => <button key={s} className="secondary" aria-pressed={extras.includes(s)} onClick={() => setExtras(extras.includes(s) ? extras.filter((x) => x !== s) : [...extras, s])}>{s}</button>)}
            </div>
            {error}
            <div className="actions"><button disabled={!stream || !!busy} onClick={() => save('/onboarding/stream', { stream, extra_subjects: extras }, 'stream')}>Continue</button></div>
          </>
        )}
        {['exams', 'results'].includes(step) && (
          <>
            {step === 'exams'
              ? <><h2>Which entrance exams have you taken, or plan to take?</h2><p className="muted">These are the common ones for {data.stream}.</p></>
              : <><h2>Where are you with these exams?</h2><p className="muted">If a result is out, add it, because it decides which colleges fit you.</p></>}
            <ExamForm part={step === 'exams' ? 'pick' : 'results'} busy={!!busy} submitLabel={step === 'exams' ? 'Continue' : 'Continue to the counselor'} onPicked={() => { setErrors({}); setStep('results'); window.scrollTo(0, 0) }} onSubmit={saveExams} />
            {errors.exams && <p className="notice error" role="alert">{errors.exams}</p>}
          </>
        )}
      </section>
      {step === 'results' && children}
      {at > 0 && <button className="link" disabled={!!busy} onClick={() => { setErrors({}); setStep(order[at - 1]) }}>Back</button>}
    </>
  )
}
