import request from '../utils/request'

export const list = params => request.get('/buildings', { params })
export const save = (id, body, rooms = []) => id ? request.put('/buildings/' + id, body) : request.post('/buildings', { building: body, rooms })
export const disable = id => request.post('/buildings/' + id + '/disable')
export const readOne = id => request.get('/buildings/' + id)
export const removeOne = id => request.delete('/buildings/' + id)
