import { useMemo } from 'react'
import { BrowserRouter, Route, Routes } from 'react-router'
import {
  askTutor,
  fetchSources,
  fetchUsage,
  taskApi as realTaskApi,
  type Source,
  type StudentUsage,
  type TaskApi,
  type TutorResponse,
} from './api'
import { AppShell } from './components/AppShell'
import { AgentLabPage } from './pages/preview/AgentLabPage'
import { HomePage } from './pages/home/HomePage'
import { HowItWorksPage } from './pages/info/HowItWorksPage'
import { NotFoundPage } from './pages/info/NotFoundPage'
import { ProfessorViewPage } from './pages/preview/ProfessorViewPage'
import { SourcesPage } from './pages/info/SourcesPage'
import { TaskRoute } from './pages/TaskPage'
import { TasksPage } from './pages/TasksPage'
import { TutorPage } from './pages/TutorPage'

interface Props {
  ask?: (question: string) => Promise<TutorResponse>
  loadUsage?: () => Promise<StudentUsage>
  loadSources?: () => Promise<Source[]>
  taskApi?: TaskApi
}

const defaultSources = () => fetchSources()

export default function App({ ask = askTutor, loadUsage = fetchUsage, loadSources = defaultSources, taskApi }: Props) {
  const api = useMemo(() => taskApi ?? realTaskApi(), [taskApi])
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AppShell />}>
          <Route index element={<HomePage />} />
          <Route path="tutor" element={<TutorPage ask={ask} loadUsage={loadUsage} loadSources={loadSources} />} />
          <Route path="tasks" element={<TasksPage api={api} />} />
          <Route path="tasks/:taskId" element={<TaskRoute api={api} />} />
          <Route path="agent-lab" element={<AgentLabPage />} />
          <Route path="results" element={<ProfessorViewPage />} />
          <Route path="sources" element={<SourcesPage loadSources={loadSources} />} />
          <Route path="how-it-works" element={<HowItWorksPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
