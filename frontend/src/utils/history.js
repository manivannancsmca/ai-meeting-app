/** One line about how a transcript version was made. */
export function describeVersion({ origin, restoredVersion, createdBy, fileName }) {
  const by = createdBy ? ` by ${createdBy}` : ''
  const from = fileName ? ` ${fileName}` : ' a deleted file'
  return {
    IMPORT: `Uploaded:${from}`,
    SPEECH: `Transcribed from${from}`,
    EDIT: `Corrected${by}`,
    RESTORE: `Version ${restoredVersion} restored${by}`,
  }[origin]
}

/** Keeps the changed lines and their neighbours. Longer unchanged passages become { skipped: number of lines }. */
export function withContext(lines, neighbours = 1) {
  const near = (i) => lines.slice(Math.max(0, i - neighbours), i + neighbours + 1).some((line) => line.change)
  const result = []
  lines.forEach((line, i) => {
    if (near(i)) result.push(line)
    else if (result.at(-1)?.skipped) result.at(-1).skipped++
    else result.push({ skipped: 1 })
  })
  return result
}
