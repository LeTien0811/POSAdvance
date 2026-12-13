import { Component } from "@angular/core";
import { RouterOutlet } from "@angular/router";
import { MainNavLayoutComponent } from "../components/nav/main-nav.component";

@Component({
    selector: 'layout-main',
    imports: [RouterOutlet, MainNavLayoutComponent],
    templateUrl: './main-layout.component.html',
})
export class MainLayout{}