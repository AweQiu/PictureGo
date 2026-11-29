import request from './request'

export function getSpaceUsageAnalyze(data: SpaceAnalyzeRequest) {
  return request.post<unknown, SpaceUsageAnalyzeResponse>('/space/analyze/usage', data)
}

export function getSpaceCategoryAnalyze(data: SpaceAnalyzeRequest) {
  return request.post<unknown, SpaceCategoryAnalyzeResponse[]>('/space/analyze/category', data)
}

export function getSpaceTagAnalyze(data: SpaceAnalyzeRequest) {
  return request.post<unknown, SpaceTagAnalyzeResponse[]>('/space/analyze/tag', data)
}

export function getSpaceSizeAnalyze(data: SpaceAnalyzeRequest) {
  return request.post<unknown, SpaceSizeAnalyzeResponse[]>('/space/analyze/size', data)
}

export function getSpaceUserAnalyze(data: SpaceUserAnalyzeRequest) {
  return request.post<unknown, SpaceUserAnalyzeResponse[]>('/space/analyze/user', data)
}

export function getSpaceRankAnalyze(data: SpaceRankAnalyzeRequest) {
  return request.post<unknown, Space[]>('/space/analyze/rank', data)
}
