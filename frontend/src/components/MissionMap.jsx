import {
  MapContainer,
  TileLayer,
  Marker,
  Popup
} from 'react-leaflet';
import '../styles/maps.css';
import { Link } from 'react-router-dom';

import {
  missionIcon,
  validCoordinates
} from '../missionLocation';

export default function MissionMap({ missions }) {

  const geoMissions = missions.filter((m) =>
    validCoordinates(m.latitude, m.longitude)
  );

  if (!geoMissions.length) {
    return (
      <div className="map-box" role="status">
        Nessuna missione con posizione disponibile.
      </div>
    );
  }

  const center = [
    geoMissions[0].latitude,
    geoMissions[0].longitude
  ];

  return (
    <div className="map-box">

      <MapContainer
        key={center.join()}
        center={center}
        zoom={13}
        className="mission-map mission-map-explore"
      >

        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
          url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
        />

        {geoMissions.map((m) => (

          <Marker
            icon={missionIcon}
            key={m.id}
            position={[m.latitude, m.longitude]}
          >

            <Popup>
              <strong>{m.title}</strong>
              <br />

              <span>
                {m.category} • {m.type === 'SECRET_TIMED'
                  ? 'Segreta a tempo'
                  : 'Ordinaria'}
              </span>

              <br />

              <span>{m.points} punti</span>

              <br />

              <Link to={`/missions/${m.id}`}>
                Apri dettagli →
              </Link>

            </Popup>

          </Marker>

        ))}

      </MapContainer>

    </div>
  );
}