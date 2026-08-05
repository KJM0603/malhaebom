pipeline {
    agent any

    options {
        // 잡 설정의 GitLab connection('gitlab')을 사용해 빌드 상태를 MR에 보고한다.
        gitLabConnection('gitlab')
    }

    stages {
        stage('Set Environment') {
            steps {
                script {
                    updateGitlabCommitStatus name: 'jenkins', state: 'running'

                    // Merge Request 이벤트로 트리거된 빌드는 '검증만' 하고 배포하지 않는다.
                    env.IS_MR = (env.gitlabActionType == 'MERGE') ? 'true' : 'false'

                    def branch = env.gitlabTargetBranch ?: env.GIT_BRANCH ?: sh(script: 'git rev-parse --abbrev-ref HEAD', returnStdout: true).trim()
                    if (branch?.contains('master')) {
                        env.DEPLOY_ENV = 'prod'
                        env.COMPOSE_FILE = 'docker-compose.prod.yml'
                    } else {
                        env.DEPLOY_ENV = 'dev'
                        env.COMPOSE_FILE = 'docker-compose.dev.yml'
                    }
                    echo "IS_MR=${env.IS_MR}, DEPLOY_ENV=${env.DEPLOY_ENV} (branch: ${branch})"
                }
            }
        }

        stage('Load Env') {
            steps {
                sh 'cp /var/jenkins_home/env/.env.${DEPLOY_ENV} .env'
            }
        }

        stage('Test') {
            parallel {
                stage('Backend Test') {
                    steps {
                        sh 'docker build --target test -f backend/Dockerfile backend'
                    }
                }
                stage('Frontend Lint and Build') {
                    steps {
                        sh 'docker build --target test -f frontend/Dockerfile frontend'
                    }
                }
            }
        }

        stage('Build') {
            steps {
                sh 'docker compose -f ${COMPOSE_FILE} -p ${DEPLOY_ENV} build'
            }
        }

        stage('Deploy') {
            when { expression { env.IS_MR != 'true' } }
            steps {
                sh 'docker compose -f ${COMPOSE_FILE} -p ${DEPLOY_ENV} up -d'
            }
        }

        stage('Cleanup') {
            when { expression { env.IS_MR != 'true' } }
            steps {
                sh 'docker image prune -f'
            }
        }
    }

    post {
        success {
            updateGitlabCommitStatus name: 'jenkins', state: 'success'
            echo "${env.DEPLOY_ENV} ${env.IS_MR == 'true' ? '검증' : '배포'} 성공"
        }
        failure {
            updateGitlabCommitStatus name: 'jenkins', state: 'failed'
            echo "${env.DEPLOY_ENV} 실패 — Console Output 확인"
        }
        aborted {
            updateGitlabCommitStatus name: 'jenkins', state: 'canceled'
        }
    }
}
