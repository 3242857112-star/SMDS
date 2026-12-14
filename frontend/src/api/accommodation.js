import request from '../utils/request'

const base = '/accommodations'

export const listAccommodations = (params) => request.get(base, { params })
export const listAccommodationLogs = (id) => request.get(`${base}/${id}/logs`)
export const checkIn = (body) => request.post(`${base}/check-in`, body)
export const checkOut = (id, body) => request.post(`${base}/${id}/check-out`, body)
export const transfer = (id, body) => request.post(`${base}/${id}/transfer`, body)
export const readOne = id => request.get('/accommodations/' + id)
