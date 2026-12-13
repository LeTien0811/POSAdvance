import { Component } from "@angular/core";
import { BaseFieldDirectives } from "../../../directives/base-field.directive";
import { NzInputModule } from 'ng-zorro-antd/input';
import { NzSpaceModule } from "ng-zorro-antd/space";
import { NgIcon, provideIcons } from "@ng-icons/core";
import { matMailOutline } from '@ng-icons/material-icons/outline'
import {  ReactiveFormsModule } from "@angular/forms";

@Component({
    selector: 'component-field-normal',
    templateUrl: './normal-field.component.html',
    imports: [NzInputModule, NzSpaceModule, NgIcon, ReactiveFormsModule],
    standalone: true,
    providers: [provideIcons({ matMailOutline })]
})

export class NormalFieldComponent extends BaseFieldDirectives {

}