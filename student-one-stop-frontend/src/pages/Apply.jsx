import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../api.js'
import Academics from '../components/Academics.jsx'

/** The in-app application to the demo college. */
export default function Apply() {
  const { id } = useParams()
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => { api('/demo-college/application').then(setData).catch((e) => setError(e.message)) }, [])
  const submit = async (event) => {
    event.preventDefault()
    const body = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true); setError('')
    try { setData(await api('/demo-college/application', { method: 'POST', body })); window.scrollTo(0, 0) }
    catch (e) { setError(e.message) }
    setBusy(false)
  }
  const back = <Link className="back" to={`/list/${id}`}>Back to college</Link>
  if (!data) return <>{back}{error ? <div className="notice error" role="alert">{error}</div> : <p role="status">Loading…</p>}</>
  const sent = data.application
  if (sent) return (
    <>
      {back}
      <h1>Application submitted</h1>
      <p className="lead">{data.college_name} has your application for {sent.course_name}.</p>
      <section className="card">
        <div className="row"><h2>Status</h2><span className="pill">{sent.status}</span></div>
        <p>Sent on {new Date(sent.submitted_at).toLocaleString('en-IN', { dateStyle: 'long', timeStyle: 'short' })} as {sent.full_name}, {sent.email}. The status changes here when the college updates it.</p>
      </section>
      <Link className="button" to="/list">Back to my list</Link>
    </>
  )
  return (
    <>
      {back}
      <h1>Apply to {data.college_name}</h1>
      <p className="lead">This is a practice college inside the app. Your application goes to its dashboard straight away.</p>
      <form onSubmit={submit}>
        <section className="card">
          <h2>Your details</h2>
          <div className="two">
            <label>Full name<input name="full_name" required maxLength={100} defaultValue={data.student.full_name} autoComplete="name" /></label>
            <label>Email<input value={data.student.email} readOnly /></label>
            <label>Phone (optional)<input name="phone" type="tel" maxLength={20} defaultValue={data.student.phone ?? ''} autoComplete="tel" /></label>
            <label>City (optional)<input name="city" maxLength={100} defaultValue={data.city} /></label>
            <label>Course<select name="course_name" required defaultValue=""><option value="" disabled>Choose</option>{data.courses.map((c) => <option key={c}>{c}</option>)}</select></label>
          </div>
        </section>
        <section className="card">
          <h2>Your interests</h2>
          <label>What are you interested in?<textarea name="interests" rows={3} required maxLength={1000} placeholder="For example: business, public speaking and football" /></label>
          <label>Why this course? (optional)<textarea name="statement" rows={3} maxLength={2000} /></label>
        </section>
        <section className="card">
          <h2>Your marks</h2>
          <p className="muted">These come from your marksheets and exam scores, and go with your application. To fix one, use the <Link to="/documents">Documents</Link> page first.</p>
          <Academics academics={data.academics} />
        </section>
        {error && <p className="notice error" role="alert">{error}</p>}
        <div className="actions"><button disabled={busy}>{busy ? 'Submitting…' : 'Submit application'}</button></div>
      </form>
    </>
  )
}
