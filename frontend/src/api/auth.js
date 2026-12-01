import { apiFetch } from './cliente'

export function registrar({ nombre, email, password }) {
  return apiFetch('/auth/registro', {
    method: 'POST',
    body: JSON.stringify({ nombre, email, password }),
  })
}

export function iniciarSesion({ email, password }) {
  return apiFetch('/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email, password }),
  })
}
