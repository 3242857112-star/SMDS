import request from '../utils/request'
export const getHealth=()=>request.get('/health')
