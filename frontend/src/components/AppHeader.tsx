import { useNavigate } from 'react-router-dom';
import { Header, type HeaderProps } from './Header';

export type AppHeaderProps = Omit<
  HeaderProps,
  'onLogoClick' | 'onBack' | 'onForward' | 'onMyPageClick'
>;

/** Header에 react-router 내비게이션을 연결한 래퍼. 실제 화면에서는 이 컴포넌트를 사용한다. */
export function AppHeader(props: AppHeaderProps) {
  const navigate = useNavigate();
  const myPagePath = props.role === 'teacher' ? '/teacher/mypage' : '/mypage';

  return (
    <Header
      {...props}
      onLogoClick={() => navigate('/')}
      onBack={() => navigate(-1)}
      onForward={() => navigate(1)}
      onMyPageClick={() => navigate(myPagePath)}
    />
  );
}
