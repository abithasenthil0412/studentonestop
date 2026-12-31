import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api.js'
import ExamForm from '../components/ExamForm.jsx'
import MarksTable from '../components/MarksTable.jsx'
import Onboarding, { TENTH, TWELFTH } from '../components/Onboarding.jsx'
import Picker from '../components/Picker.jsx'

const CERTIFICATE = 'Certificate'

export default function Documents() {
  const navigate = useNavigate()
  const [data, setData] = useState(null)
  const [steps, setSteps] = useState(null) // the step that the first questions start from, while they are open
  const [busy, setBusy] = useState('')
  const [errors, setErrors] = useState({})
  const [saved, setSaved] = useState(false)
  useEffect(() => { api('/onboarding').then((d) => { setData(d); if (!d.complete) setSteps(d.next_step) }).catch((e) => setErrors({ page: e.message })) }, [])

  const upload = async (type, files) => {
    setBusy(type); setErrors({})
    const failed = []
    for (const file of files) {
      const body = new FormData()
      body.append('document_type', type)
      body.append('file', file)
      try { setData(await api('/documents/upload', { method: 'POST', body })) }
      catch (e) { failed.push(files.length > 1 ? `${file.name}: ${e.message}` : e.message) }
    }
    setBusy('')
    if (failed.length) setErrors({ [type]: failed.join(' ') })
  }
  const saveExams = async (exams) => {
    setBusy('exams'); setErrors({}); setSaved(false)
    try { await api('/exams', { method: 'PUT', body: { exams } }); setSaved(true) }
    catch (e) { setErrors({ exams: e.message }) }
    setBusy('')
  }
  const remove = async (id) => {
    setErrors({})
    try { await api(`/documents/${id}`, { method: 'DELETE' }); setData(await api('/onboarding')) }
    catch (e) { setErrors({ [CERTIFICATE]: e.message }) }
  }

  if (!data) return errors.page ? <div className="notice error" role="alert">{errors.page}</div> : <p role="status">Loading…</p>
  const slot = { data, busy, errors, upload }
  const certificates = (
    <section className="card">
      <h2>Certificates and achievements <span className="muted">optional</span></h2>
      <p className="muted">Olympiads, sports, music, dance or any other skill. PDF, JPG or PNG, up to 10 MB each.</p>
      <ul className="plain">
        {data.documents.filter((d) => d.document_type === CERTIFICATE).map((d) => (
          <li key={d.id} className="row"><span>{d.document_name}</span><button className="link" onClick={() => remove(d.id)} aria-label={`Remove ${d.document_name}`}>Remove</button></li>
        ))}
      </ul>
      {data.achievements.length > 0 && <ul className="tags">{data.achievements.map((a, i) => <li key={i}>{[a.title, a.result, a.achieved_year].filter(Boolean).join(' · ')}</li>)}</ul>}
      <Picker type={CERTIFICATE} label="Add certificates" secondary accept=".pdf,.jpg,.jpeg,.png" multiple busy={busy} error={errors[CERTIFICATE]} upload={upload} />
    </section>
  )
  if (steps) return (
    <Onboarding data={data} setData={setData} start={steps} upload={upload} busy={busy} setBusy={setBusy} errors={errors} setErrors={setErrors} onDone={() => navigate('/counselor')}>{certificates}</Onboarding>
  )
  return (
    <>
      <div className="row head"><h1>Your documents</h1><button className="secondary" onClick={() => { setSaved(false); setErrors({}); setSteps('tenth') }}>Change my answers</button></div>
      <p className="lead">Check that we have your marks right. To fix a marksheet, upload a clearer copy, or choose "Change my answers" to type the marks in.</p>
      <div className="two">
        <Marksheet {...slot} type={TENTH} exam="10th Board" />
        <Marksheet {...slot} type={TWELFTH} exam="12th Board" />
      </div>
      <section className="card">
        <h2>Entrance exams</h2>
        <p className="muted">Common exams for {data.stream}{data.extra_subjects.length > 0 && ` with ${data.extra_subjects.join(', ')}`}.</p>
        <ExamForm busy={!!busy} submitLabel="Save my exams" onSubmit={saveExams} />
        {errors.exams && <p className="notice error" role="alert">{errors.exams}</p>}
        {saved && <p className="notice" role="status">Saved. Your college list now uses these exams.</p>}
      </section>
      {certificates}
      <div className="actions"><button onClick={() => navigate('/counselor')}>Go to the AI Counselor</button></div>
    </>
  )
}

function Marksheet({ data, type, exam, busy, errors, upload }) {
  const have = data.academic_records.some((r) => r.exam_type === exam)
  const predicted = type === TWELFTH && !have
  return (
    <section className="card">
      <h2>{type}</h2>
      {predicted && <p className="muted">Not published yet. Upload it here when it is out (PDF).</p>}
      {predicted && data.academic_records.some((r) => r.exam_type === '12th Predicted') && <h3>Predicted marks</h3>}
      <MarksTable data={data} exam={predicted ? '12th Predicted' : exam} />
      <Picker type={type} secondary={have} label={have ? 'Replace' : `Upload ${type.toLowerCase()}`} accept=".pdf" busy={busy} error={errors[type]} upload={upload} />
    </section>
  )
}
