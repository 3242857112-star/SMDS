import request from '../utils/request'

export const list = params => request.get('/repairs', { params })
export const detail = id => request.get('/repairs/' + id)
export const submit = body => request.post('/repairs', body)
export const act = (id, action, body) => request.post('/repairs/' + id + '/actions/' + action, body)
