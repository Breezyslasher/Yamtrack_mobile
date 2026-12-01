import SwiftUI

@main
struct YamtrackApp: App {
    @State private var appState = AppState()

    var body: some Scene {
        WindowGroup {
            Group {
                if appState.client != nil {
                    MainTabView()
                } else {
                    LoginView()
                }
            }
            .environment(appState)
            // yamtrack:// links; kept until signed in, then opened.
            .onOpenURL { url in
                if let link = DeepLink(url: url) { appState.pendingLink = link }
            }
            .tint(Theme.accent)
            .preferredColorScheme(.dark)
        }
    }
}

struct MainTabView: View {
    enum Tab: Hashable { case home, library, calendar, search, settings }

    @Environment(AppState.self) private var appState
    @State private var tab: Tab = .home
    @State private var homePath = NavigationPath()

    var body: some View {
        TabView(selection: $tab) {
            NavigationStack(path: $homePath) { HomeView().mediaDestinations() }
                .tabItem { Label("Home", systemImage: "house") }
                .tag(Tab.home)
            NavigationStack { LibraryView().mediaDestinations() }
                .tabItem { Label("Library", systemImage: "books.vertical") }
                .tag(Tab.library)
            NavigationStack { CalendarView().mediaDestinations() }
                .tabItem { Label("Calendar", systemImage: "calendar") }
                .tag(Tab.calendar)
            NavigationStack { SearchView().mediaDestinations() }
                .tabItem { Label("Search", systemImage: "magnifyingglass") }
                .tag(Tab.search)
            NavigationStack { SettingsView().mediaDestinations() }
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(Tab.settings)
        }
        .onAppear(perform: openPendingLink)
        .onChange(of: appState.pendingLink) { openPendingLink() }
    }

    /// Opens a yamtrack:// link on the Home tab, over a fresh stack, so Back
    /// leads to Home (title, then its season's episodes for a season link).
    private func openPendingLink() {
        guard let link = appState.pendingLink else { return }
        appState.pendingLink = nil
        tab = .home
        var path = NavigationPath()
        for screen in link.screens {
            if let media = screen as? MediaRef { path.append(media) }
            else if let season = screen as? SeasonRef { path.append(season) }
            else if let list = screen as? ListRef { path.append(list) }
        }
        homePath = path
    }
}
