import axios from 'axios'
import {ElMessage} from 'element-plus'
const request=axios.create({baseURL:import.meta.env.VITE_API_BASE_URL || '/api',timeout:10000})
request.interceptors.request.use(config=>config)
request.interceptors.response.use(response=>response.data,error=>{ElMessage.error(error.response?.data?.message || '无法连接服务，请检查后端运行状态');return Promise.reject(error)})
export default request