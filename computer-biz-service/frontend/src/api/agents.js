import { http } from './http'

/** 客服名录：转交时选人 */
export async function listAgents() {
  const { data } = await http.get('/agents')
  return data
}
