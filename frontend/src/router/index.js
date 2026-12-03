import {createRouter,createWebHistory} from 'vue-router'
import Layout from '../layout/MainLayout.vue'
import Home from '../views/Home.vue'
import Login from '../views/Login.vue'
import NotFound from '../views/NotFound.vue'
export default createRouter({history:createWebHistory(),routes:[{path:'/',component:Layout,children:[{path:'',component:Home,meta:{title:'系统首页'}}]},{path:'/login',component:Login},{path:'/:pathMatch(.*)*',component:NotFound}]})