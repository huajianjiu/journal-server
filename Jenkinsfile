pipeline {
    agent any

    options {
        buildDiscarder(logRotator(numToKeepStr: '20'))
        disableConcurrentBuilds()
        timeout(time: 60, unit: 'MINUTES')
        timestamps()
    }

    environment {
        REGISTRY_HOST = 'ccr.ccs.tencentyun.com'
        IMAGE_REPOSITORY = 'ccr.ccs.tencentyun.com/jiyun-walnut/jiyun-walnut-api'
        PROD_DEPLOY_HOST = '62.234.16.157'
        PROD_DEPLOY_HOST_KEY_ALIAS = '192.168.192.206'
        PROD_DEPLOY_USER = 'journal-deploy'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_SHORT = sh(
                        script: 'git rev-parse --short=12 HEAD',
                        returnStdout: true
                    ).trim()
                    env.IMAGE_TAG = "journal-prod-${env.BUILD_NUMBER}-${env.GIT_SHORT}"
                    env.IS_MAIN = sh(
                        script: "git branch -r --contains HEAD | grep -q 'origin/main' && echo true || echo false",
                        returnStdout: true
                    ).trim()
                    if (env.IS_MAIN != 'true') {
                        error('Production deployment only supports commits on origin/main')
                    }
                }
            }
        }

        stage('Test') {
            steps {
                sh 'mvn -B -ntp test'
            }
        }

        stage('Build image') {
            steps {
                sh '''
                  docker build \
                    --build-arg VCS_REF="$GIT_COMMIT" \
                    --build-arg BUILD_DATE="$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
                    --tag "$IMAGE_REPOSITORY:$IMAGE_TAG" \
                    .
                '''
            }
        }

        stage('Publish image') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'tencent-tcr-publish',
                        usernameVariable: 'REGISTRY_USERNAME',
                        passwordVariable: 'REGISTRY_PASSWORD'
                    )
                ]) {
                    sh '''
                      set +x
                      printf '%s' "$REGISTRY_PASSWORD" | docker login "$REGISTRY_HOST" \
                        --username "$REGISTRY_USERNAME" \
                        --password-stdin
                      docker push "$IMAGE_REPOSITORY:$IMAGE_TAG"
                    '''
                }
            }
        }

        stage('Deploy production') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'tencent-tcr-publish',
                        usernameVariable: 'REGISTRY_USERNAME',
                        passwordVariable: 'REGISTRY_PASSWORD'
                    )
                ]) {
                    sshagent(credentials: ['journal-prod-deploy-ssh']) {
                        sh '''
                          set +x
                          printf '%s' "$REGISTRY_PASSWORD" | ssh \
                            -o BatchMode=yes \
                            -o StrictHostKeyChecking=yes \
                            -o HostKeyAlias="$PROD_DEPLOY_HOST_KEY_ALIAS" \
                            -o ConnectTimeout=10 \
                            "$PROD_DEPLOY_USER@$PROD_DEPLOY_HOST" \
                            "registry-login $REGISTRY_USERNAME"
                          ssh \
                            -o BatchMode=yes \
                            -o StrictHostKeyChecking=yes \
                            -o HostKeyAlias="$PROD_DEPLOY_HOST_KEY_ALIAS" \
                            -o ConnectTimeout=10 \
                            "$PROD_DEPLOY_USER@$PROD_DEPLOY_HOST" \
                            "deploy journal-api $IMAGE_TAG"
                        '''
                    }
                }
            }
        }
    }

    post {
        always {
            sh 'docker logout "$REGISTRY_HOST" >/dev/null 2>&1 || true'
        }
        cleanup {
            sh '''
              if [ -n "${IMAGE_TAG:-}" ]; then
                docker image rm "$IMAGE_REPOSITORY:$IMAGE_TAG" >/dev/null 2>&1 || true
              fi
            '''
        }
    }
}
