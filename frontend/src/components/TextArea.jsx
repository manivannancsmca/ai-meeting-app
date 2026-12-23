export default function TextArea({ label, ...props }) {
  return (
    <label className="block text-sm font-medium">
      {label}
      <textarea rows={3} className="mt-1.5 w-full rounded-xl border border-slate-200 px-3.5 py-2.5 font-normal outline-brand-600" {...props} />
    </label>
  )
}
