import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { HashRouter } from 'react-router-dom';
import { ServicesProvider } from './context/ServicesContext';
import App from './App';
import './index.css';

// FR08 / §8.5: no login screen in local mode — the API is called without a token.
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ServicesProvider>
      <HashRouter>
        <App />
      </HashRouter>
    </ServicesProvider>
  </StrictMode>,
);
