export default function EmptyState({ icon: Icon, title, children }) {
  return (
    <div className="rounded-3xl border border-slate-200 bg-white px-6 py-16 text-center">
      <Icon className="mx-auto size-10 text-brand-600" aria-hidden="true" />
      <h2 className="mt-4 text-lg font-medium">{title}</h2>
      <p className="mx-auto mt-1 max-w-md text-slate-500">{children}</p>
    </div>
  )
}
