import { api, upload } from './client.js'

export const MAX_FILE_BYTES = 500 * 1024 * 1024 // same limit as the server
export const ACCEPTED_FILES = '.mp3,.wav,.m4a,.aac,.mp4,.mov,.webm,.txt,.pdf,.docx,.srt,.vtt'

const post = (body) => ({ method: 'POST', body })
const put = (body) => ({ method: 'PUT', body })
const patch = (body) => ({ method: 'PATCH', body })
const remove = { method: 'DELETE' }

export const listMeetings = ({ search = '', archived = false, page = 0, size = 10 } = {}) =>
  api(`/meetings?${new URLSearchParams({ search, archived, page, size })}`)
export const getMeeting = (id) => api(`/meetings/${id}`)
export const createMeeting = (body) => api('/meetings', post(body))
export const updateMeeting = (id, body) => api(`/meetings/${id}`, put(body))
export const deleteMeeting = (id) => api(`/meetings/${id}`, remove)

export const setArchived = (id, archived) => api(`/meetings/${id}/archive`, { method: archived ? 'PUT' : 'DELETE' })

export const addParticipant = (id, body) => api(`/meetings/${id}/participants`, post(body))
export const changeAccess = (id, participantId, access) =>
  api(`/meetings/${id}/participants/${participantId}/access`, put({ access }))
export const removeParticipant = (id, participantId) => api(`/meetings/${id}/participants/${participantId}`, remove)

export const listFiles = (id) => api(`/meetings/${id}/files`)
export const uploadFile = (id, file, language, onProgress) => upload(`/meetings/${id}/files`, file, onProgress, { language })
export const deleteFile = (fileId) => api(`/files/${fileId}`, remove)
export const createFileLink = (fileId) => api(`/files/${fileId}/link`, post())
export const retryJob = (jobId) => api(`/jobs/${jobId}/retry`, post())

export const transcribeFile = (fileId, language) =>
  api(`/files/${fileId}/transcription?${new URLSearchParams({ language })}`, post())

export const getTranscript = (id) => api(`/meetings/${id}/transcript`)
export const editTranscript = (id, body) => api(`/meetings/${id}/transcript`, patch(body))
export const listTranscriptVersions = (id) => api(`/meetings/${id}/transcript/versions`)
export const getTranscriptChanges = (id, version) => api(`/meetings/${id}/transcript/versions/${version}`)
export const restoreTranscript = (id, version) => api(`/meetings/${id}/transcript/versions/${version}/restore`, post())
