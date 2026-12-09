import { useAuthStore } from '@/stores/auth'

// v-perm="'CODE'" 或 v-perm="['CODE_A', 'CODE_B']"（任一满足即显示）。
// 只控制入口可见性，服务端仍会按最新授权重新校验。
function check(value) {
  const auth = useAuthStore()
  const codes = Array.isArray(value) ? value : [value]
  return auth.hasAny(codes.filter((code) => code !== undefined && code !== null))
}

export const permDirective = {
  mounted(el, binding) {
    if (!check(binding.value)) {
      el.remove()
    }
  }
}

export const permAllDirective = {
  mounted(el, binding) {
    const auth = useAuthStore()
    const codes = Array.isArray(binding.value) ? binding.value : [binding.value]
    if (!auth.hasAll(codes)) {
      el.remove()
    }
  }
}
