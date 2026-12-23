export default function ErrorMessage({ error }) {
  if (!error) return null
  return (
    <p role="alert" className="rounded-xl bg-red-50 px-4 py-3 text-sm text-red-700">
      {error.message}
    </p>
  )
}
