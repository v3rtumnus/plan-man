// Jenkins multibranch job "plan-man": builds every discovered branch, deploys master only.
// Tests gate the deploy: a red `check` (tests + JaCoCo gate) deploys nothing.
// The sources come from the branch being built (implicit checkout scm), never a hard-coded
// branch, so a branch job can no longer build and deploy master.

pipeline {
    agent any

    triggers {
        pollSCM('*/5 * * * *')
    }

    options {
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
    }

    stages {
        stage('Test and build') {
            // Pull requests (forks included) build nothing: the build runs on the homelab host.
            when { not { changeRequest() } }
            steps {
                sh './gradlew --no-daemon clean check bootJar'
            }
        }

        stage('Deploy service') {
            when { branch 'master' }
            steps {
                // The homelab's own pipeline may be recreating stacks: wait for its lock.
                sh '''
                    for i in $(seq 1 60); do
                        [ -e /opt/appl/.git/git-pull-in-progress ] || break
                        echo "homelab deploy in progress, waiting"; sleep 10
                    done
                    [ ! -e /opt/appl/.git/git-pull-in-progress ]
                '''
                sh 'docker compose -f /opt/appl/plan-man/docker-compose.yml -p plan-man down'
                sh 'cp build/libs/plan-man.jar /opt/appl/plan-man/docker/plan-man.jar'
                sh 'docker compose -f /opt/appl/plan-man/docker-compose.yml -p plan-man up -d'
                // Fails the build when the app does not come up (e.g. a bean wiring crash loop).
                sh '/opt/appl/plan-man/.healthcheck'
            }
        }
    }
}
