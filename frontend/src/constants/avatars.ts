import cat from '../assets/avatars/cat.png';
import dog from '../assets/avatars/dog.png';
import fox from '../assets/avatars/fox.png';
import hamster from '../assets/avatars/hamster.png';
import panda from '../assets/avatars/panda.png';
import rabbit from '../assets/avatars/rabbit.png';
import tiger from '../assets/avatars/tiger.png';
import wolf from '../assets/avatars/wolf.png';

export interface Avatar {
  id: string;
  label: string;
  icon: string;
  /** 백엔드 OnboardingRequest.profileImageId(1~8)와 매핑되는 값. 배열 순서(index+1)로 고정한다. */
  profileImageId: number;
}

export const AVATARS: readonly Avatar[] = [
  { id: 'cat', label: '고양이', icon: cat, profileImageId: 1 },
  { id: 'dog', label: '강아지', icon: dog, profileImageId: 2 },
  { id: 'fox', label: '여우', icon: fox, profileImageId: 3 },
  { id: 'hamster', label: '햄스터', icon: hamster, profileImageId: 4 },
  { id: 'panda', label: '판다', icon: panda, profileImageId: 5 },
  { id: 'rabbit', label: '토끼', icon: rabbit, profileImageId: 6 },
  { id: 'tiger', label: '호랑이', icon: tiger, profileImageId: 7 },
  { id: 'wolf', label: '늑대', icon: wolf, profileImageId: 8 },
];

export function findAvatarByProfileImageId(profileImageId: number | null | undefined): Avatar {
  return AVATARS.find((avatar) => avatar.profileImageId === profileImageId) ?? AVATARS[0];
}
