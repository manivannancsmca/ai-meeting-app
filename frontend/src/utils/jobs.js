export const isActiveJob = (job) => ['QUEUED', 'RUNNING'].includes(job?.status)

const LABELS = { QUEUED: 'Waiting', COMPLETED: 'Ready', FAILED: 'Failed' }

/** What a badge shows: the percentage while the work is running, otherwise the state. */
export const jobLabel = (job) => (job.status === 'RUNNING' ? `${job.progress ?? 0}%` : LABELS[job.status])
