import { useState } from 'react'

const STATES = ['Andaman and Nicobar Islands','Andhra Pradesh','Arunachal Pradesh','Assam','Bihar','Chandigarh','Chhattisgarh','Dadra and Nagar Haveli and Daman and Diu','Delhi','Goa','Gujarat','Haryana','Himachal Pradesh','Jammu and Kashmir','Jharkhand','Karnataka','Kerala','Ladakh','Lakshadweep','Madhya Pradesh','Maharashtra','Manipur','Meghalaya','Mizoram','Nagaland','Odisha','Puducherry','Punjab','Rajasthan','Sikkim','Tamil Nadu','Telangana','Tripura','Uttar Pradesh','Uttarakhand','West Bengal']

export default function PreferencesForm({ busy, onSubmit }) {
  const [error, setError] = useState('')
  const submit = (event) => {
    event.preventDefault()
    const f = Object.fromEntries(new FormData(event.currentTarget))
    const min = f.minimum_annual_fee ? Number(f.minimum_annual_fee) : null, max = Number(f.maximum_annual_fee)
    if (min != null && min > max) return setError('The lowest fee cannot be more than the highest fee.')
    setError('')
    onSubmit({ ...f, minimum_annual_fee: min, maximum_annual_fee: max, maximum_distance_km: f.maximum_distance_km ? Number(f.maximum_distance_km) : null })
  }
  return (
    <form className="card" onSubmit={submit}>
      <h2>College preferences</h2>
      <fieldset disabled={busy}>
        <div className="two">
          <label>Lowest fee a year in ₹ (optional)<input name="minimum_annual_fee" type="number" min="0" max="99999999" /></label>
          <label>Highest fee a year in ₹<input name="maximum_annual_fee" type="number" min="1" max="99999999" required /></label>
          <label>Home city<input name="home_city" required maxLength={100} /></label>
          <label>Home state<select name="home_state" required defaultValue=""><option value="" disabled>Choose</option>{STATES.map((s) => <option key={s}>{s}</option>)}</select></label>
          <label>How far would you move?<select name="relocation" defaultValue="Within my state"><option>Stay in my city</option><option>Within my state</option><option>Anywhere in India</option></select></label>
          <label>Farthest distance in km (optional)<input name="maximum_distance_km" type="number" min="1" max="20000" /></label>
          <label>College type<select name="gender_preference"><option>No preference</option><option>Co-ed</option><option>Boys only</option><option>Girls only</option></select></label>
        </div>
        {error && <p className="notice error" role="alert">{error}</p>}
        <button>{busy ? 'Finding colleges…' : 'Find my colleges'}</button>
      </fieldset>
    </form>
  )
}
