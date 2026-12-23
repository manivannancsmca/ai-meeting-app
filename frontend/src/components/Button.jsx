export default function Button({ className = '', ...props }) {
  return (
    <button
      className={`rounded-xl bg-brand-600 px-4 py-2.5 font-medium text-white shadow-sm hover:bg-brand-700 disabled:opacity-60 ${className}`}
      {...props}
    />
  )
}
