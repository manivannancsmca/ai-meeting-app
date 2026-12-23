// Names of the server's fixed values, in the order in which they are offered.
export const STATUS = { PENDING: 'Pending', IN_PROGRESS: 'In progress', BLOCKED: 'Blocked', COMPLETED: 'Completed', CANCELLED: 'Cancelled' }
export const PRIORITY = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' }
export const DECISION_TYPE = { CONFIRMED: 'Confirmed', PROPOSED: 'Proposed', OPEN: 'Open', REJECTED: 'Rejected' }
export const CATEGORY = { PRODUCT: 'Product', TECHNICAL: 'Technical', BUDGET: 'Budget', PLANNING: 'Planning', PEOPLE: 'People', OTHER: 'Other' }
const FIELDS = { title: 'Title', description: 'Description', assignee: 'Assignee', dueDate: 'Due date', priority: 'Priority', status: 'Status' }

/** One line of the change history, for example "Status: Pending → Completed". */
export function describeChange({ field, oldValue, newValue }) {
  const names = field === 'status' ? STATUS : field === 'priority' ? PRIORITY : {}
  const show = (value) => (value === null ? 'empty' : names[value] ?? value)
  return `${FIELDS[field] ?? field}: ${show(oldValue)} → ${show(newValue)}`
}
