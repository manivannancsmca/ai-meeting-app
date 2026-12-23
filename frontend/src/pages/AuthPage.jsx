import { useState } from 'react'
import { Link } from 'react-router'
import { useAuth } from '../auth/AuthContext.jsx'
import Button from '../components/Button.jsx'
import Logo from '../components/Logo.jsx'
import TextField from '../components/TextField.jsx'

/** Sign in and registration share one form. */
export default function AuthPage({ mode }) {
  const isRegister = mode === 'register'
  const auth = useAuth()
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event) {
    event.preventDefault()
    const values = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    setError(null)
    try {
      await auth[mode](values)
    } catch (e) {
      setError(e)
      setBusy(false)
    }
  }

  return (
    <main className="grid min-h-screen place-items-center p-4">
      <div className="w-full max-w-md rounded-3xl border border-slate-200 bg-white p-8 shadow-sm">
        <Logo />
        <h1 className="mt-6 text-2xl font-semibold">{isRegister ? 'Create your account' : 'Welcome back'}</h1>
        <form onSubmit={handleSubmit} className="mt-6 space-y-4">
          {error && (
            <p role="alert" className="rounded-xl bg-red-50 px-4 py-3 text-sm text-red-700">
              {error.message}
            </p>
          )}
          {isRegister && (
            <TextField label="Name" name="displayName" autoComplete="name" required maxLength={100} error={error?.fields.displayName} />
          )}
          <TextField label="Email" name="email" type="email" autoComplete="email" required error={error?.fields.email} />
          <TextField
            label="Password"
            name="password"
            type="password"
            autoComplete={isRegister ? 'new-password' : 'current-password'}
            required
            minLength={isRegister ? 10 : undefined}
            maxLength={72}
            hint={isRegister ? 'At least 10 characters' : undefined}
            error={error?.fields.password}
          />
          <Button type="submit" disabled={busy} className="w-full">
            {busy ? 'Please wait…' : isRegister ? 'Create account' : 'Sign in'}
          </Button>
        </form>
        <p className="mt-6 text-center text-sm text-slate-500">
          {isRegister ? 'Already have an account? ' : 'New here? '}
          <Link className="font-medium text-brand-600 hover:underline" to={isRegister ? '/login' : '/register'}>
            {isRegister ? 'Sign in' : 'Create an account'}
          </Link>
        </p>
      </div>
    </main>
  )
}
