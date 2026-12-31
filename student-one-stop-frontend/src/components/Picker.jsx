/** A file button. busy is the type that is being read now, if any. */
export default function Picker({ type, label, accept, multiple, secondary, busy, error, upload }) {
  return (
    <>
      <label className={`button ${secondary ? 'secondary' : ''} ${busy ? 'disabled' : ''}`}>
        {busy === type ? 'Reading your document…' : label}
        <input type="file" className="visually-hidden" accept={accept} multiple={multiple} disabled={!!busy} onChange={(e) => { const files = [...e.target.files]; e.target.value = ''; if (files.length) upload(type, files) }} />
      </label>
      {error && <p className="notice error" role="alert">{error}</p>}
    </>
  )
}
