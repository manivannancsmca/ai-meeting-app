import { Plus } from 'lucide-react'
import { decisions as resource } from '../api/insights.js'
import { useEditableList } from '../hooks/useEditableList.js'
import { CATEGORY, DECISION_TYPE } from '../utils/labels.js'
import Button from './Button.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import ItemButtons from './ItemButtons.jsx'
import ItemDialog from './ItemDialog.jsx'
import Select from './Select.jsx'
import SourceLink from './SourceLink.jsx'
import TextArea from './TextArea.jsx'
import TextField from './TextField.jsx'

const HEADINGS = { CONFIRMED: 'Confirmed decisions', PROPOSED: 'Proposals, not decided', OPEN: 'Open, needs more discussion', REJECTED: 'Rejected proposals' }

export default function DecisionsPanel({ meeting, decisions, canEdit, seekFor, onChanged }) {
  const list = useEditableList({ meetingId: meeting.id, resource, onChanged })
  const editing = list.editing
  return (
    <div className="space-y-6">
      <ErrorMessage error={list.error} />
      {canEdit && (
        <Button onClick={() => list.setEditing({})} className="flex items-center gap-2">
          <Plus className="size-4" aria-hidden="true" /> Add decision
        </Button>
      )}
      {decisions.length === 0 && <p className="text-slate-500">No decisions.</p>}
      {Object.keys(DECISION_TYPE).filter((type) => decisions.some((d) => d.type === type)).map((type) => (
        <section key={type}>
          <h2 className="mb-2 text-lg font-medium">{HEADINGS[type]}</h2>
          <ul className="space-y-3">
            {decisions.filter((d) => d.type === type).map((d) => (
              <li key={d.id} className="rounded-2xl border border-slate-200 p-4">
                <div className="flex items-start gap-2">
                  <p className="min-w-0 flex-1 font-medium wrap-break-word">{d.title}</p>
                  {canEdit && <ItemButtons name={d.title} onEdit={() => list.setEditing(d)} onRemove={() => list.remove(d)} />}
                </div>
                {d.description && <p className="mt-1 whitespace-pre-line text-slate-600">{d.description}</p>}
                <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2 text-sm text-slate-600">
                  {canEdit && (
                    <Select aria-label={`Type of ${d.title}`} options={DECISION_TYPE} value={d.type} onChange={(e) => list.update(d, { type: e.target.value })} />
                  )}
                  <span>{CATEGORY[d.category]}</span>
                  {d.owner && <span>{d.owner}</span>}
                  <SourceLink source={d.source} onSeek={seekFor(d.source)} />
                </div>
              </li>
            ))}
          </ul>
        </section>
      ))}
      {editing && (
        <ItemDialog key={editing.id} title={editing.id ? 'Edit decision' : 'New decision'} onSave={list.save} onClose={() => list.setEditing(null)}>
          <TextField label="Title" name="title" required maxLength={300} defaultValue={editing.title} />
          <TextArea label="Description (optional)" name="description" maxLength={5000} defaultValue={editing.description ?? ''} />
          <TextField label="Owner (optional)" name="owner" maxLength={100} defaultValue={editing.owner ?? ''} autoComplete="off" />
          <div className="grid grid-cols-2 gap-4">
            <Select label="Type" name="type" options={DECISION_TYPE} defaultValue={editing.type ?? 'CONFIRMED'} />
            <Select label="Category" name="category" options={CATEGORY} defaultValue={editing.category ?? 'OTHER'} />
          </div>
        </ItemDialog>
      )}
    </div>
  )
}
