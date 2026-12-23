import { Pencil, Trash2 } from 'lucide-react'

export default function ItemButtons({ name, onEdit, onRemove }) {
  const style = 'rounded-lg p-1.5 text-slate-500 hover:bg-slate-100'
  return (
    <span className="flex shrink-0">
      <button type="button" onClick={onEdit} aria-label={`Edit ${name}`} className={style}><Pencil className="size-4" /></button>
      <button type="button" onClick={onRemove} aria-label={`Remove ${name}`} className={style}><Trash2 className="size-4" /></button>
    </span>
  )
}
