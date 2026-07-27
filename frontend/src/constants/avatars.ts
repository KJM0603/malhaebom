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
}

export const AVATARS: readonly Avatar[] = [
  { id: 'cat', label: '고양이', icon: cat },
  { id: 'dog', label: '강아지', icon: dog },
  { id: 'fox', label: '여우', icon: fox },
  { id: 'hamster', label: '햄스터', icon: hamster },
  { id: 'panda', label: '판다', icon: panda },
  { id: 'rabbit', label: '토끼', icon: rabbit },
  { id: 'tiger', label: '호랑이', icon: tiger },
  { id: 'wolf', label: '늑대', icon: wolf },
];
