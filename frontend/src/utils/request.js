import axios from 'axios'
import { ElMessage } from 'element-plus'

const request = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 10000
})

let pendingToken
let expireSession = () => {}

export function onSessionExpired(callback) {
  expireSession = callback
}

export function clearCsrf() {
  pendingToken = undefined
}

export async function csrfHeaders() {
  pendingToken ??= request.get('/auth/csrf', { quiet: true })
    .then(({ data }) => data)
    .catch(error => {
      clearCsrf()
      throw error
    })
  const { headerName, token } = await pendingToken
  return { [headerName]: token }
}

request.interceptors.request.use(async config => {
  if (['post', 'put', 'patch', 'delete'].includes(config.method)) {
    for (const [name, value] of Object.entries(await csrfHeaders())) {
      config.headers.set(name, value, false)
    }
  }
  return config
})

request.interceptors.response.use(response => response.data, error => {
  const status = error.response?.status
  if ([401, 403].includes(status)) clearCsrf()
  if (status === 401 && !error.config?.quiet && error.config?.url !== "/auth/login") expireSession()
  if (!error.config?.quiet) {
    ElMessage.error(error.response?.data?.message || '无法连接服务，请检查后端运行状态')
  }
  return Promise.reject(error)
})

export default request
