import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { api, rupees } from '../api.js'
import HowToJoin from '../components/HowToJoin.jsx'

const FILTERS = [['budget', 'Budget'], ['distance', 'Distance'], ['gender', 'College type']]
const Source = ({ url }) => url ? <> <a href={url} target="_blank" rel="noopener noreferrer">Source</a></> : null

export default function CollegeDetails() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [college, setCollege] = useState(null)
  const [error, setError] = useState('')
  const [applied, setApplied] = useState(false)
  useEffect(() => { api(`/college-list/${id}`).then(setCollege).catch((e) => setError(e.message)) }, [id])
  const back = <Link className="back" to="/list">Back to list</Link>
  if (!college) return <>{back}{error ? <div className="notice error" role="alert">{error}</div> : <p role="status">Loading…</p>}</>
  return (
    <article>
      {back}
      <h1>{college.college_name}</h1>
      <p className="lead">{college.overview}</p>
      <dl className="facts">
        <div><dt>Location</dt><dd>{[college.city, college.state].filter((v, i, a) => v && a.indexOf(v) === i).join(', ') || 'Not found'}</dd></div>
        <div><dt>Ranking</dt><dd>{college.ranking || (college.is_demo ? 'None, this is a demo college' : 'No verified ranking found')}<Source url={college.ranking_source_url} /></dd></div>
        <div><dt>Fees</dt><dd>{college.annual_fee == null ? 'Not found, check the college website' : `${rupees(college.annual_fee)} a year`}{college.annual_fee != null && !college.fee_verified && ' (estimate, not verified)'}<Source url={college.fee_source_url} /></dd></div>
        <div><dt>Official website</dt><dd>{college.website ? <a href={college.website} target="_blank" rel="noopener noreferrer">{new URL(college.website).hostname}</a> : college.is_demo ? 'None, apply in this app' : 'Not found'}</dd></div>
      </dl>

      <HowToJoin join={college.how_to_join} source={college.admission_source_url} open />

      <section className="card">
      <h2>Why it is good for your courses</h2>
      {college.courses.map((c) => <section key={c.degree_id}><h3>{c.degree_name}</h3><p>{c.course_reason}</p></section>)}
      {!college.is_demo && <><h3>What students say</h3>
      <p>{college.student_feedback || 'We found no student feedback that we could verify.'}<Source url={college.feedback_source_url} /></p></>}
      </section>

      <section className="card">
      <h2>Why it suits you</h2>
      <p>{college.student_reason}</p>
      </section>

      <section className="card">
      <h2>How it fits your filters: {college.match_percentage}%</h2>
      <table className="filters"><tbody>
        {FILTERS.map(([key, label]) => (
          <tr key={key}><th scope="row">{label}</th><td><span className={`badge ${college.filter_match[key].result.toLowerCase().replace(' ', '-')}`}>{college.filter_match[key].result}</span></td><td>{college.filter_match[key].note}</td></tr>
        ))}
      </tbody></table>
      </section>

      <div className="buttons">
        {/* Only the demo college takes applications here. For the others this is still a placeholder. */}
        {college.application_status ? <Link className="button" to={`/list/${id}/apply`}>See my application: {college.application_status}</Link>
          : <button onClick={() => college.is_demo ? navigate(`/list/${id}/apply`) : setApplied(true)}>Apply Now</button>}
        <button className="secondary" onClick={() => navigate('/counselor', { state: { ask: `I have ${college.college_name} in my list. Will I be able to get in?` } })}>Ask about my chances</button>
      </div>
      {applied && <p className="notice" role="status">Applying from here is coming soon. {college.how_to_join.route?.summary}</p>}
    </article>
  )
}
