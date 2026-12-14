import { shallowRef } from 'vue'
import request, { clearCsrf, csrfHeaders, onSessionExpired } from '../utils/request'

export const currentUser = shallowRef(null)
let restoring

onSessionExpired(() => {
  currentUser.value = null
  restoring = Promise.resolve()
})

export async function restoreSession() {
  if (!restoring) {
    restoring = request.get('/auth/me', { quiet: true })
      .then(({ data }) => { currentUser.value = data })
      .catch(error => {
        if (error.response?.status !== 401) restoring = undefined
        currentUser.value = null
      })
  }
  await restoring
  return currentUser.value
}

export async function login(credentials) {
  const { data } = await request.post('/auth/login', credentials)
  clearCsrf()
  currentUser.value = data
  restoring = Promise.resolve()
}

export async function logout() {
  await request.post('/auth/logout')
  clearCsrf()
  currentUser.value = null
  restoring = Promise.resolve()
}

export { csrfHeaders }
