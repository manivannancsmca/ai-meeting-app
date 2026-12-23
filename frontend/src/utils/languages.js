import { formatLanguage } from './format.js'

/** What users can choose for a recording. The same list is in FileService.java. */
const CODES = ['ar', 'bn', 'de', 'en', 'es', 'fr', 'gu', 'hi', 'id', 'it', 'ja', 'kn', 'ko', 'ml', 'mr', 'nl', 'pa', 'pt', 'ru', 'ta', 'te', 'tr', 'ur', 'zh']

/** Entries for a Select. An empty value means that the speech model detects the language. */
export const LANGUAGE_ENTRIES = [
  ['', 'Detect automatically'],
  ...CODES.map((code) => [code, formatLanguage(code)]).sort(([, a], [, b]) => a.localeCompare(b)),
]
