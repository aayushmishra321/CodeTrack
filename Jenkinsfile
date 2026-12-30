// Declarative pipeline. Needs an agent with Docker (Testcontainers runs Postgres/Redis) and JDK 21 + Node 22 (or use the docker agents below).
// Nothing here creates cloud resources: the deploy stage only runs when DEPLOY=true and uses credentials you add to Jenkins yourself.
pipeline {
  agent any
  options { timestamps(); disableConcurrentBuilds(); timeout(time: 45, unit: 'MINUTES'); buildDiscarder(logRotator(numToKeepStr: '20')) }
  parameters {
    booleanParam(name: 'PUSH_IMAGES', defaultValue: false, description: 'Push images to REGISTRY (needs the "registry-credentials" credential)')
    booleanParam(name: 'DEPLOY', defaultValue: false, description: 'Deploy to the host in DEPLOY_HOST (needs the "deploy-ssh" credential)')
    string(name: 'REGISTRY', defaultValue: '', description: 'e.g. 123456789012.dkr.ecr.eu-west-1.amazonaws.com or ghcr.io/<owner>')
    string(name: 'DEPLOY_HOST', defaultValue: '', description: 'user@host that runs docker compose (see docs/05-deployment.md)')
    string(name: 'DATASET_REPO', defaultValue: 'https://github.com/aayushmishra321/leetcode-company-wise-problems.git', description: 'Dataset repo (separate from this one, never committed here)')
  }
  environment { IMAGE_TAG = "${env.GIT_COMMIT ? env.GIT_COMMIT.take(8) : env.BUILD_NUMBER}" }

  stages {
    stage('Dataset (read at test time only)') {
      steps { sh 'rm -rf "$WORKSPACE/.dataset" && git clone --depth 1 "$DATASET_REPO" "$WORKSPACE/.dataset"' }
    }
    stage('Backend: unit + integration tests') {
      steps { dir('backend') { sh 'DATASET_DIR="$WORKSPACE/.dataset" mvn -B verify' } }
      post { always { junit allowEmptyResults: true, testResults: 'backend/target/surefire-reports/*.xml, backend/target/failsafe-reports/*.xml' } }
    }
    stage('Frontend: lint, types, unit tests, build') {
      steps { dir('frontend') { sh 'npm ci && npx tsc --noEmit && npx eslint . && npx vitest run && npm run build' } }
    }
    stage('Images') {
      steps {
        sh 'docker build -t codetrack-backend:$IMAGE_TAG backend'
        sh 'docker build -t codetrack-frontend:$IMAGE_TAG frontend'
        sh 'docker compose -f docker-compose.yml -f docker-compose.prod.yml config -q'
      }
    }
    stage('Push images') {
      when { expression { params.PUSH_IMAGES && params.REGISTRY } }
      steps {
        withCredentials([usernamePassword(credentialsId: 'registry-credentials', usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
          sh '''
            echo "$REG_PASS" | docker login "$REGISTRY" -u "$REG_USER" --password-stdin
            for s in backend frontend; do docker tag codetrack-$s:$IMAGE_TAG $REGISTRY/codetrack-$s:$IMAGE_TAG; docker push $REGISTRY/codetrack-$s:$IMAGE_TAG; done
          '''
        }
      }
    }
    stage('Deploy') {
      when { allOf { branch 'main'; expression { params.DEPLOY && params.DEPLOY_HOST } } }
      steps {
        input message: "Deploy ${env.IMAGE_TAG} to ${params.DEPLOY_HOST}?", ok: 'Deploy'
        sshagent(credentials: ['deploy-ssh']) {
          // The host keeps its own .env (secrets never pass through Jenkins) and pulls the tag that was just pushed.
          sh '''
            ssh -o StrictHostKeyChecking=yes "$DEPLOY_HOST" "cd /opt/codetrack && git pull --ff-only && IMAGE_TAG=$IMAGE_TAG docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build && docker compose ps"
          '''
        }
      }
    }
  }
  post { failure { echo 'Build failed: see the stage above. Nothing was deployed.' } }
}
