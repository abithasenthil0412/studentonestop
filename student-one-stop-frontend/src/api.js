import { createClient } from '@supabase/supabase-js'

export const supabase = createClient(import.meta.env.VITE_SUPABASE_URL, import.meta.env.VITE_SUPABASE_ANON_KEY)
const BASE = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '')

// The demo college's login lasts as long as its browser tab, so a student can stay logged in in another tab.
const COLLEGE = 'college_token'
export const collegeToken = () => sessionStorage.getItem(COLLEGE)
export const setCollegeToken = (token) => token ? sessionStorage.setItem(COLLEGE, token) : sessionStorage.removeItem(COLLEGE)

/** Calls the Spring Boot backend as the signed-in user. Errors carry the backend's own message and status. */
export async function api(path, { method = 'GET', body } = {}) {
  const token = collegeToken() ?? (await supabase.auth.getSession()).data.session?.access_token
  const headers = token ? { Authorization: `Bearer ${token}` } : {}
  const isForm = body instanceof FormData
  if (body && !isForm) headers['Content-Type'] = 'application/json'
  let response
  try {
    response = await fetch(`${BASE}/api${path}`, { method, headers, body: body && !isForm ? JSON.stringify(body) : body })
  } catch {
    throw new Error('We could not reach the server. Check your connection and try again.')
  }
  const result = response.status === 204 ? null : await response.json().catch(() => null)
  if (!response.ok) {
    const error = new Error(response.status === 401 ? 'Your sign-in has expired. Log out and log in again.' : result?.message || 'Something went wrong. Please try again.')
    error.status = response.status
    throw error
  }
  return result
}

export const rupees = (n) => (n == null ? null : `₹${Number(n).toLocaleString('en-IN', { maximumFractionDigits: 0 })}`)
