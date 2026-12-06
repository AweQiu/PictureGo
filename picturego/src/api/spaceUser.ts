import request from './request'

export function listMyTeamSpace() {
  return request.post<unknown, SpaceUserVO[]>('/spaceUser/list/my')
}

export function listSpaceUser(data: SpaceUserQueryRequest) {
  return request.post<unknown, SpaceUserVO[]>('/spaceUser/list', data)
}

export function editSpaceUser(data: SpaceUserEditRequest) {
  return request.post<unknown, boolean>('/spaceUser/edit', data)
}

export function deleteSpaceUser(data: DeleteRequest) {
  return request.post<unknown, boolean>('/spaceUser/delete', data)
}
