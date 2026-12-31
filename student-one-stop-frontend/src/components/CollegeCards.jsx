import { Link } from 'react-router-dom'
import { rupees } from '../api.js'
import HowToJoin from './HowToJoin.jsx'

export default function CollegeCards({ colleges }) {
  return (
    <ul className="colleges">
      {colleges.map((c) => (
        <li key={c.id} className="college">
          <Link to={`/list/${c.id}`}>
            <span className="grow"><strong>{c.college_name}</strong>{c.is_demo && <span className="pill">Demo: apply in this app</span>}
              <span className="muted">{[[c.city, c.state].filter((v, i, a) => v && a.indexOf(v) === i).join(', '), c.college_type !== 'Unknown' && c.college_type].filter(Boolean).join(' · ')}</span>
              <span className="muted">{c.is_demo ? 'A practice college, not a real one' : c.ranking || 'No verified ranking found'}</span></span>
            <span className="side"><strong className="score">{c.match_percentage}% match</strong>
              <span className="muted">{c.annual_fee == null ? 'Fee not found' : `${rupees(c.annual_fee)} a year${c.fee_verified ? '' : ' (estimate)'}`}</span></span>
          </Link>
          {c.how_to_join && <HowToJoin join={c.how_to_join} />}
        </li>
      ))}
    </ul>
  )
}
