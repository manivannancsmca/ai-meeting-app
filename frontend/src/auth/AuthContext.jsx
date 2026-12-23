import { createContext, use, useEffect, useState } from 'react'
import { api, refreshSession, setSession, setSessionEndHandler } from '../api/client.js'

const AuthContext = createContext(null)

export const useAuth = () => use(AuthContext)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    setSessionEndHandler(() => setUser(null))
    // After a page reload the refresh cookie restores the session.
    refreshSession()
      .then((session) => setUser(session.user))
      .catch(() => setUser(null))
      .finally(() => setLoading(false))
  }, [])

  async function signIn(path, body) {
    const session = await api(path, { method: 'POST', body })
    setSession(session)
    setUser(session.user)
  }

  const value = {
    user,
    loading,
    login: (body) => signIn('/auth/login', body),
    register: (body) => signIn('/auth/register', body),
    async logout() {
      await api('/auth/logout', { method: 'POST' })
      setSession(null)
      setUser(null)
    },
  }
  return <AuthContext value={value}>{children}</AuthContext>
}
