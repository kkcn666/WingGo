/** 校园楼栋点位（演示用归一化坐标 0–1000；非真实地理数据）。 */

export interface PickupSpot {
  name: string
  x: number
  y: number
}

export const CAMPUS_SPOTS: PickupSpot[] = [
  { name: '东区 1 号宿舍楼', x: 310, y: 520 },
  { name: '东区 2 号宿舍楼', x: 365, y: 575 },
  { name: '图书馆南门', x: 500, y: 330 },
  { name: '教学楼 A 座', x: 420, y: 250 },
  { name: '西区生活广场', x: 620, y: 700 },
  { name: '体育馆东门', x: 720, y: 540 },
  { name: '北门驿站', x: 520, y: 130 },
  { name: '教师公寓', x: 150, y: 700 },
]
