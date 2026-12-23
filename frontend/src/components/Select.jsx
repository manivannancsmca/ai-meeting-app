/** @param options object of value and label. Use entries, a list of [value, label], when the order of numbers matters. */
export default function Select({ options, entries = Object.entries(options), label, className = '', ...props }) {
  const select = (
    <select className={`rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm outline-brand-600 ${className}`} {...props}>
      {entries.map(([value, text]) => (
        <option key={value} value={value}>{text}</option>
      ))}
    </select>
  )
  if (!label) return select
  return (
    <label className="block text-sm font-medium">
      {label}
      <span className="mt-1.5 block font-normal *:w-full">{select}</span>
    </label>
  )
}
