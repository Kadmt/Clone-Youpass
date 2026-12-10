import './HomePage.css'

export function HomePage() {
  return (
    <main className="home-page">
      <section className="home-page__panel" aria-labelledby="home-title">
        <p className="home-page__eyebrow">YOUPASS</p>
        <h1 id="home-title" className="home-page__title">Frontend is ready.</h1>
        <p className="home-page__description">
          React, TypeScript and Vite with plain CSS and Feature-Sliced Design.
        </p>
        <p className="home-page__status">Ready for interface development.</p>
      </section>
    </main>
  )
}
