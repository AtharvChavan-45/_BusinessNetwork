// Declarative pipeline for Friends Business Network.
// Agent needs: JDK 21, Node 24, Docker (for Testcontainers, image builds and Trivy), Go 1.24 optional.
// Credentials (Jenkins > Manage Credentials): 'sonar-token' (secret text). SonarQube server named 'SonarQube'
// in Manage Jenkins > System (SonarQube Scanner plugin). Both are optional: stages are skipped without them.
pipeline {
  agent any
  options {
    timestamps()
    timeout(time: 60, unit: 'MINUTES')
    buildDiscarder(logRotator(numToKeepStr: '20'))
    disableConcurrentBuilds()
  }
  environment {
    SONAR_ENABLED = "${env.SONAR_ENABLED ?: 'false'}"
  }
  stages {
    stage('Backend: test') {
      steps {
        dir('backend') { sh './mvnw -B verify' }
      }
      post {
        always {
          junit allowEmptyResults: true, testResults: 'backend/target/surefire-reports/*.xml, backend/target/failsafe-reports/*.xml'
          archiveArtifacts allowEmptyArchive: true, artifacts: 'backend/target/site/jacoco/**'
        }
      }
    }
    stage('Web + mobile: lint, typecheck, build') {
      parallel {
        stage('Web') {
          steps {
            dir('web') { sh 'npm ci && npm run lint && npm run typecheck && npm run build' }
          }
        }
        stage('Mobile') {
          steps {
            dir('mobile') { sh 'npm ci && npm run lint && npm run typecheck' }
          }
        }
        stage('Chaincode') {
          steps {
            dir('blockchain/chaincode/fbnaudit') {
              sh 'docker run --rm -v "$PWD":/src -w /src golang:1.24-alpine sh -c "go vet ./... && go test ./..."'
            }
          }
        }
      }
    }
    stage('SonarQube') {
      when { environment name: 'SONAR_ENABLED', value: 'true' }
      steps {
        withSonarQubeEnv('SonarQube') {
          dir('backend') { sh './mvnw -B -DskipTests org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.projectKey=fbn-backend' }
        }
        timeout(time: 10, unit: 'MINUTES') { waitForQualityGate abortPipeline: true }
      }
    }
    stage('Docker images') {
      steps {
        sh 'docker build -t fbn-backend:${BUILD_NUMBER} backend'
        sh 'docker build -t fbn-web:${BUILD_NUMBER} web'
      }
    }
    stage('Trivy') {
      steps {
        sh '''
          TRIVY="docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v $PWD:/repo -v trivy-cache:/root/.cache aquasec/trivy:latest"
          $TRIVY fs --config /repo/trivy.yaml /repo
          $TRIVY image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 fbn-backend:${BUILD_NUMBER}
          $TRIVY image --severity CRITICAL,HIGH --ignore-unfixed --exit-code 1 fbn-web:${BUILD_NUMBER}
        '''
      }
    }
  }
}
