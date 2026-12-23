import { useEffect, useState } from 'react'
import { createFileLink } from '../api/meetings.js'
import ErrorMessage from './ErrorMessage.jsx'

/** Plays a recording through a signed link. */
export default function RecordingPlayer({ file, playerRef }) {
  const [url, setUrl] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let active = true
    createFileLink(file.id).then(
      (link) => active && setUrl(link.url),
      (e) => active && setError(e),
    )
    return () => {
      active = false
    }
  }, [file.id])

  if (error) return <ErrorMessage error={error} />
  const isVideo = file.contentType.startsWith('video/')
  const Player = isVideo ? 'video' : 'audio'
  return (
    <Player
      ref={playerRef}
      src={url ?? undefined}
      controls
      preload="metadata"
      aria-label={`Recording ${file.name}`}
      onError={() => url && setError(new Error('This recording cannot be played in the browser. You can download it in the Files tab.'))}
      className={isVideo ? 'aspect-video w-full rounded-2xl bg-black' : 'w-full'}
    />
  )
}
