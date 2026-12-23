import { api } from './client.js'

export const getSummaryState = (id) => api(`/meetings/${id}/summaries/current`)
export const getSummaryVersion = (id, version) => api(`/meetings/${id}/summaries/${version}`)
export const listSummaryVersions = (id) => api(`/meetings/${id}/summaries`)
export const requestNotes = (id) => api(`/meetings/${id}/summaries`, { method: 'POST' })

/** Action items and decisions offer the same calls. */
const collection = (name) => ({
  list: (id) => api(`/meetings/${id}/${name}`),
  create: (id, body) => api(`/meetings/${id}/${name}`, { method: 'POST', body }),
  update: (id, itemId, body) => api(`/meetings/${id}/${name}/${itemId}`, { method: 'PUT', body }),
  remove: (id, itemId) => api(`/meetings/${id}/${name}/${itemId}`, { method: 'DELETE' }),
})

export const actionItems = collection('action-items')
export const decisions = collection('decisions')
export const getActionItemHistory = (id, itemId) => api(`/meetings/${id}/action-items/${itemId}/history`)
