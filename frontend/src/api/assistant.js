import { api } from './client.js'

/** @param meetingId null searches all meetings */
export const askQuestion = (question, meetingId, history) =>
  api('/assistant/questions', { method: 'POST', body: { question, meetingId, history } })

/** The tokens of today: { limit, used, startsAgainAt }. A limit of 0 means that there is none. */
export const getBudget = () => api('/assistant/budget')
