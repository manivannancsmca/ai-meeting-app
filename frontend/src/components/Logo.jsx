import { Sparkles } from 'lucide-react'

export default function Logo() {
  return (
    <span className="flex items-center gap-2 text-lg font-semibold">
      <Sparkles className="size-6 text-brand-600" aria-hidden="true" />
      SummarAIze
    </span>
  )
}
