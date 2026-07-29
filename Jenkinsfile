pipeline {
    agent any

    stages {
        stage('Set Environment') {
            steps {
                script {
                    def branch = env.GIT_BRANCH ?: sh(script: 'git rev-parse --abbrev-ref HEAD', returnStdout: true).trim()
                    if (branch.contains('master')) {
                        env.DEPLOY_ENV = 'prod'
                        env.COMPOSE_FILE = 'docker-compose.prod.yml'
                    } else {
                        env.DEPLOY_ENV = 'dev'
                        env.COMPOSE_FILE = 'docker-compose.dev.yml'
                    }
                    echo "Deploying: ${env.DEPLOY_ENV} (branch: ${branch})"
                }
            }
        }

        stage('Load Env') {
            steps {
                sh 'cp /var/jenkins_home/env/.env.${DEPLOY_ENV} .env'
            }
        }

        stage('Build') {
            steps {
                sh 'docker compose -f ${COMPOSE_FILE} -p ${DEPLOY_ENV} build'
            }
        }

        stage('Deploy') {
            steps {
                sh 'docker compose -f ${COMPOSE_FILE} -p ${DEPLOY_ENV} up -d'
            }
        }

        stage('Cleanup') {
            steps {
                sh 'docker image prune -f'
            }
        }
    }

    post {
        success { echo "${env.DEPLOY_ENV} 배포 성공" }
        failure { echo "${env.DEPLOY_ENV} 배포 실패 — Console Output 확인" }
    }
}