import request from '../utils/request'

export const list = params => request.get('/rooms', { params })
export const save = (id, body) => id ? request.put('/rooms/' + id, body.room) : request.post('/rooms', body)
export const status = (id, next) => request.post('/rooms/' + id + '/status', { status: next })
export const readOne = id => request.get('/rooms/' + id)
export const removeOne = id => request.delete('/rooms/' + id)
