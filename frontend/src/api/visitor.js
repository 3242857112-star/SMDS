import request from '../utils/request'

const root = '/visitors'

function visitorPath(id) {
  if (typeof id !== 'string' || !/^[1-9]\d{0,18}$/.test(id)) {
    throw new TypeError('访问单编号必须是十进制字符串')
  }
  return root + '/' + encodeURIComponent(id)
}

function writeHeaders(headers) {
  if (!headers || Object.keys(headers).length === 0) {
    throw new Error('公共 CSRF 客户端尚未接入')
  }
  return { headers }
}

export const listVisitors = params => request.get(root, { params })
export const getVisitor = id => request.get(visitorPath(id))
export const registerVisitor = (data, headers) => request.post(root, data, writeHeaders(headers))
export const enterVisitor = (id, data, headers) =>
  request.post(visitorPath(id) + '/check-in', data, writeHeaders(headers))
export const leaveVisitor = (id, data, headers) =>
  request.post(visitorPath(id) + '/check-out', data, writeHeaders(headers))
export const cancelVisitor = (id, data, headers) =>
  request.delete(visitorPath(id), { ...writeHeaders(headers), data })
export const updateVisitor = (id, data, headers) =>
  request.put(visitorPath(id), data, writeHeaders(headers))
