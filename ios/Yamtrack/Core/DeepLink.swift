import Foundation

/// A `yamtrack://` link, the same forms the Android app opens:
///
///     yamtrack://media/<type>/<source>/<id>                    a title
///     yamtrack://media/tv/<source>/<id>/<season>[/<episode>]   a season's episodes
///     yamtrack://lists/<id>                                    a list
///
/// `media` and `lists` are the URL's host here, not its path.
enum DeepLink: Equatable {
    case media(MediaRef)
    case season(MediaRef, SeasonRef)
    case list(Int)

    init?(url: URL) {
        guard url.scheme?.lowercased() == "yamtrack" else { return nil }
        var parts = url.pathComponents.filter { $0 != "/" && !$0.isEmpty }
        if let host = url.host(), !host.isEmpty { parts.insert(host, at: 0) }

        switch parts.first?.lowercased() {
        case "media":
            guard parts.count >= 4, let type = MediaType(rawValue: parts[1].lowercased()) else { return nil }
            let source = parts[2], id = parts[3]
            // Seasons and episodes open their show (MediaRef maps them to tv).
            let show = MediaRef(type: type, source: source, mediaId: id, title: "")
            if show.type == .tv, parts.count >= 5, let season = Int(parts[4]) {
                self = .season(show, SeasonRef(source: source, showId: id, season: season))
            } else {
                self = .media(show)
            }
        case "lists":
            guard parts.count >= 2, let id = Int(parts[1]) else { return nil }
            self = .list(id)
        default:
            return nil
        }
    }

    /// The screens to push, in order, on a navigation stack.
    var screens: [AnyHashable] {
        switch self {
        case .media(let show): return [show]
        case .season(let show, let season): return [show, season]
        case .list(let id): return [ListRef(id: id)]
        }
    }
}
