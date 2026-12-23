import { Plus } from 'lucide-react'
import { useId } from 'react'
import { actionItems, getActionItemHistory } from '../api/insights.js'
import { useEditableList } from '../hooks/useEditableList.js'
import { useLoad } from '../hooks/useLoad.js'
import { formatDate } from '../utils/format.js'
import { describeChange, PRIORITY, STATUS } from '../utils/labels.js'
import Button from './Button.jsx'
import ErrorMessage from './ErrorMessage.jsx'
import ItemButtons from './ItemButtons.jsx'
import ItemDialog from './ItemDialog.jsx'
import Select from './Select.jsx'
import SourceLink from './SourceLink.jsx'
import TextArea from './TextArea.jsx'
import TextField from './TextField.jsx'

export default function ActionItemsPanel({ meeting, items, canEdit, seekFor, onChanged }) {
  const list = useEditableList({ meetingId: meeting.id, resource: actionItems, onChanged })
  return (
    <div className="space-y-4">
      <ErrorMessage error={list.error} />
      {canEdit && (
        <Button onClick={() => list.setEditing({})} className="flex items-center gap-2">
          <Plus className="size-4" aria-hidden="true" /> Add action item
        </Button>
      )}
      {items.length === 0 && <p className="text-slate-500">No action items.</p>}
      <ul className="space-y-3">
        {items.map((item) => (
          <li key={item.id} className="rounded-2xl border border-slate-200 p-4">
            <div className="flex items-start gap-2">
              <p className={`min-w-0 flex-1 font-medium wrap-break-word ${['COMPLETED', 'CANCELLED'].includes(item.status) ? 'text-slate-500 line-through' : ''}`}>{item.title}</p>
              {canEdit && <ItemButtons name={item.title} onEdit={() => list.setEditing(item)} onRemove={() => list.remove(item)} />}
            </div>
            {item.description && <p className="mt-1 whitespace-pre-line text-slate-600">{item.description}</p>}
            <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2 text-sm text-slate-600">
              {canEdit ? (
                <Select aria-label={`Status of ${item.title}`} options={STATUS} value={item.status} onChange={(e) => list.update(item, { status: e.target.value })} />
              ) : (
                <span>{STATUS[item.status]}</span>
              )}
              <span>{item.assignee ?? 'Nobody assigned'}</span>
              {item.needsConfirmation && (
                <span className="inline-flex items-center gap-2 rounded-full bg-amber-50 px-2.5 py-1 text-xs text-amber-900">
                  Not certain
                  {canEdit && (
                    <button type="button" onClick={() => list.update(item, { assigneeConfirmed: true })} className="font-medium underline">
                      Confirm {item.assignee}
                    </button>
                  )}
                </span>
              )}
              <span>{item.dueDate ? `Due ${formatDate(item.dueDate)}` : item.dueText ? `Due “${item.dueText}”, no exact date` : 'No due date'}</span>
              {item.priority !== 'MEDIUM' && <span>{PRIORITY[item.priority]} priority</span>}
              <SourceLink source={item.source} onSeek={seekFor(item.source)} />
            </div>
          </li>
        ))}
      </ul>
      {list.editing && (
        <ActionItemDialog key={list.editing.id} meeting={meeting} item={list.editing} onSave={list.save} onClose={() => list.setEditing(null)} />
      )}
    </div>
  )
}

function ActionItemDialog({ meeting, item, onSave, onClose }) {
  const listId = useId()
  return (
    <ItemDialog
      title={item.id ? 'Edit action item' : 'New action item'}
      onClose={onClose}
      onSave={(values) => onSave({ ...values, dueDate: values.dueDate || null, assigneeConfirmed: true })}
      footer={item.id && <History meetingId={meeting.id} itemId={item.id} />}
    >
      <TextField label="Title" name="title" required maxLength={300} defaultValue={item.title} />
      <TextArea label="Description (optional)" name="description" maxLength={5000} defaultValue={item.description ?? ''} />
      <TextField
        label="Assignee"
        name="assignee"
        list={listId}
        maxLength={100}
        autoComplete="off"
        defaultValue={item.assignee ?? ''}
        hint={item.needsConfirmation ? 'The transcript does not clearly say who does this. Saving confirms the name.' : undefined}
      />
      <datalist id={listId}>
        {[...new Set([meeting.ownerName, ...meeting.participants.map((p) => p.displayName)])].map((name) => <option key={name} value={name} />)}
      </datalist>
      <TextField label="Due date" name="dueDate" type="date" defaultValue={item.dueDate ?? ''} hint={item.dueText ? `In the meeting: “${item.dueText}”` : undefined} />
      <div className="grid grid-cols-2 gap-4">
        <Select label="Priority" name="priority" options={PRIORITY} defaultValue={item.priority ?? 'MEDIUM'} />
        <Select label="Status" name="status" options={STATUS} defaultValue={item.status ?? 'PENDING'} />
      </div>
    </ItemDialog>
  )
}

function History({ meetingId, itemId }) {
  const { data } = useLoad(() => getActionItemHistory(meetingId, itemId), [meetingId, itemId])
  if (!data?.length) return null
  return (
    <section className="mt-6 border-t border-slate-200 pt-4 text-sm">
      <h3 className="mb-2 font-medium">History</h3>
      <ul className="space-y-2 text-slate-600">
        {data.map((change, i) => (
          <li key={i} className="wrap-break-word">
            {describeChange(change)}
            <span className="block text-xs text-slate-500">{change.changedBy ?? 'Deleted account'}, {new Date(change.changedAt).toLocaleString()}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
